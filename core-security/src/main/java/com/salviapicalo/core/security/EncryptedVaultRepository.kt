package com.salviapicalo.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.salviapicalo.core.model.AppLanguage
import com.salviapicalo.core.model.AppThemeMode
import com.salviapicalo.core.model.ImageQualityPreset
import com.salviapicalo.core.model.MediaUrlBridgeConfig
import com.salviapicalo.core.model.ProviderCredentials
import com.salviapicalo.core.model.RoutingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.salviaSettingsDataStore by preferencesDataStore(name = "salvia_picalo_prefs")

class KeystoreCipher(private val alias: String = "salvia_picalo_vault_key_v1") {
    private val keyStore: KeyStore? by lazy {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        }.getOrNull()
    }

    // Ephemeral fallback used ONLY when AndroidKeyStore is absent (e.g., JVM unit tests)
    val isHardwareKeyStoreAvailable: Boolean get() = keyStore != null

    private fun getOrCreateKey(): SecretKey? {
        val ks = keyStore ?: return null
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val secretKey = getOrCreateKey() ?: return ""
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            "enc:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse { "" }
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty() || !stored.startsWith("enc:")) return ""
        return runCatching {
            val secretKey = getOrCreateKey() ?: return ""
            val combined = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
            val ivSize = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrElse { "" }
    }
}

class EncryptedVaultRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("salvia_encrypted_vault", Context.MODE_PRIVATE)
    private val cipher = KeystoreCipher()
    private val _vaultVersion = MutableStateFlow(0L)
    val vaultVersion: StateFlow<Long> = _vaultVersion.asStateFlow()

    fun getCredentials(providerId: String): ProviderCredentials {
        val apiKey = cipher.decrypt(prefs.getString("key_$providerId", "").orEmpty())
        val baseUrl = cipher.decrypt(prefs.getString("url_$providerId", "").orEmpty())
        val modelOrSpace = cipher.decrypt(prefs.getString("model_$providerId", "").orEmpty())
        return ProviderCredentials(
            apiKey = apiKey,
            baseUrl = baseUrl,
            modelOrSpace = modelOrSpace
        )
    }

    fun saveCredentials(providerId: String, credentials: ProviderCredentials) {
        prefs.edit()
            .putString("key_$providerId", cipher.encrypt(credentials.apiKey.trim()))
            .putString("url_$providerId", cipher.encrypt(credentials.baseUrl.trim()))
            .putString("model_$providerId", cipher.encrypt(credentials.modelOrSpace.trim()))
            .apply()
        _vaultVersion.value += 1
    }

    fun clearCredentials(providerId: String) {
        prefs.edit()
            .remove("key_$providerId")
            .remove("url_$providerId")
            .remove("model_$providerId")
            .apply()
        _vaultVersion.value += 1
    }

    fun hasApiKey(providerId: String): Boolean = getCredentials(providerId).apiKey.isNotBlank()

    fun getUrlBridgeConfig(): MediaUrlBridgeConfig {
        val enabled = prefs.getBoolean("bridge_enabled", false)
        val key = cipher.decrypt(prefs.getString("bridge_imgbb_key", "").orEmpty())
        return MediaUrlBridgeConfig(enabled = enabled, imgBbApiKey = key)
    }

    fun saveUrlBridgeConfig(config: MediaUrlBridgeConfig) {
        prefs.edit()
            .putBoolean("bridge_enabled", config.enabled)
            .putString("bridge_imgbb_key", cipher.encrypt(config.imgBbApiKey.trim()))
            .apply()
        _vaultVersion.value += 1
    }
}

data class UserSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK_STUDIO,
    val qualityPreset: ImageQualityPreset = ImageQualityPreset.BALANCED_1024,
    val routingMode: RoutingMode = RoutingMode.AutoSmart,
    val userConsentAccepted: Boolean = false
)

class AppSettingsRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val QUALITY_PRESET = stringPreferencesKey("quality_preset")
        val ROUTING_LOCKED_ID = stringPreferencesKey("routing_locked_id")
        val CONSENT = booleanPreferencesKey("user_consent_accepted")
    }

    val settingsFlow: Flow<UserSettings> = context.salviaSettingsDataStore.data.map { p ->
        val lockedId = p[Keys.ROUTING_LOCKED_ID].orEmpty()
        UserSettings(
            language = AppLanguage.fromTag(p[Keys.LANGUAGE]),
            themeMode = AppThemeMode.fromKey(p[Keys.THEME_MODE]),
            qualityPreset = ImageQualityPreset.fromKey(p[Keys.QUALITY_PRESET]),
            routingMode = if (lockedId.isNotBlank()) RoutingMode.Locked(lockedId) else RoutingMode.AutoSmart,
            userConsentAccepted = p[Keys.CONSENT] ?: false
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.salviaSettingsDataStore.edit { it[Keys.LANGUAGE] = language.tag }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.salviaSettingsDataStore.edit { it[Keys.THEME_MODE] = mode.storageKey }
    }

    suspend fun setQualityPreset(preset: ImageQualityPreset) {
        context.salviaSettingsDataStore.edit { it[Keys.QUALITY_PRESET] = preset.storageKey }
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        context.salviaSettingsDataStore.edit {
            when (mode) {
                is RoutingMode.AutoSmart -> it[Keys.ROUTING_LOCKED_ID] = ""
                is RoutingMode.Locked -> it[Keys.ROUTING_LOCKED_ID] = mode.providerId
            }
        }
    }

    suspend fun setConsentAccepted(accepted: Boolean) {
        context.salviaSettingsDataStore.edit { it[Keys.CONSENT] = accepted }
    }
}
