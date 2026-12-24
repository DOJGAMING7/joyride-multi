package inc.`fun`.joyride.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import java.security.Key
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** The chosen AI. API keys are encrypted with a key that never leaves the phone's keystore. */
internal class LlmSettings(context: Context) {
    private val store = context.getSharedPreferences("llm", Context.MODE_PRIVATE)
    private val alias = "joyride.llm"

    var provider: LlmProvider
        get() = LlmProvider.of(store.getString("provider", null))
        set(value) = store.edit().putString("provider", value.id).apply()

    var speak: Boolean
        get() = store.getBoolean("speak", true)
        set(value) = store.edit().putBoolean("speak", value).apply()

    fun model(provider: LlmProvider) = store.getString("model." + provider.id, null) ?: provider.defaultModel
    fun vision(provider: LlmProvider) = store.getBoolean("vision." + provider.id, true)
    fun baseUrl(provider: LlmProvider) = if (provider == LlmProvider.CUSTOM) store.getString("url", null).orEmpty() else provider.baseUrl
    fun hasKey(provider: LlmProvider) = store.contains("key." + provider.id)

    fun key(provider: LlmProvider): String {
        val saved = store.getString("key." + provider.id, null) ?: return ""
        return runCatching { decrypt(saved) }.getOrElse {
            // The keystore can be reset, for example by a restore. The value is useless then.
            store.edit().remove("key." + provider.id).apply()
            ""
        }
    }

    fun save(config: LlmConfig) {
        val id = config.provider.id
        val edit = store.edit().putString("provider", id).putString("model.$id", config.model)
            .putBoolean("vision.$id", config.vision).putBoolean("speak", config.speak)
        if (config.provider == LlmProvider.CUSTOM) edit.putString("url", config.baseUrl)
        if (config.key.isEmpty()) edit.remove("key.$id") else edit.putString("key.$id", encrypt(config.key))
        edit.apply()
    }

    fun forget(provider: LlmProvider) = store.edit().remove("key." + provider.id).apply()

    /** The API to use for the next session, or null for ChatGPT's own Skydive. */
    fun active(): LlmConfig? {
        val chosen = provider
        if (chosen == LlmProvider.CHATGPT) return null
        return LlmConfig(chosen, baseUrl(chosen), model(chosen), key(chosen), vision(chosen), speak)
    }

    /** Whether an API provider has everything it needs. ChatGPT tracks its own sign-in. */
    val ready: Boolean get() {
        val chosen = provider
        return chosen != LlmProvider.CHATGPT && model(chosen).isNotEmpty() && baseUrl(chosen).isNotEmpty() &&
            (chosen == LlmProvider.CUSTOM || hasKey(chosen))
    }

    private fun secret(): Key {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keys.getKey(alias, null) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val data = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, data.copyOf(12)))
        return String(cipher.doFinal(data, 12, data.size - 12))
    }
}
