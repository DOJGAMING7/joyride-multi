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
internal class LlmSettings(private val context: Context) : RestBook {
    private val store = context.getSharedPreferences("llm", Context.MODE_PRIVATE)
    private val alias = "joyride.llm"

    var provider: LlmProvider
        get() = LlmProvider.of(store.getString("provider", null))
        set(value) = store.edit().putString("provider", value.id).apply()

    var speak: Boolean
        get() = store.getBoolean("speak", true)
        set(value) = store.edit().putBoolean("speak", value).apply()

    var autoSwitch: Boolean
        get() = store.getBoolean("auto_switch", true)
        set(value) = store.edit().putBoolean("auto_switch", value).apply()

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

    /** Store a provider. A backup keeps the current choice and only joins the line behind it. */
    fun save(config: LlmConfig, main: Boolean = true) {
        val id = config.provider.id
        val edit = store.edit().putString("model.$id", config.model)
            .putBoolean("vision.$id", config.vision).putBoolean("speak", config.speak)
            // It just answered, so an old limit no longer counts.
            .remove("rest.$id").remove("rest." + LlmRouter.name(config))
        if (main) edit.putString("provider", id)
        if (!store.contains("added.$id")) edit.putLong("added.$id", System.currentTimeMillis())
        if (config.provider == LlmProvider.CUSTOM) edit.putString("url", config.baseUrl)
        if (config.key.isEmpty()) edit.remove("key.$id") else edit.putString("key.$id", encrypt(config.key))
        edit.apply()
    }

    fun forget(provider: LlmProvider) {
        val edit = store.edit().remove("key." + provider.id).remove("added." + provider.id)
        if (provider == LlmProvider.CUSTOM) edit.remove("url")
        edit.apply()
    }

    /** The line of AIs as the user sees it, starting with the main one. */
    fun order(): List<LlmProvider> = (plan() ?: afterSkydive())?.configs.orEmpty().map { it.provider }

    private fun config(provider: LlmProvider) =
        LlmConfig(provider, baseUrl(provider), model(provider), key(provider), vision(provider), speak)

    /** Whether this provider has everything it needs. ChatGPT tracks its own sign-in. */
    fun isSetUp(provider: LlmProvider): Boolean = model(provider).isNotEmpty() && when (provider) {
        LlmProvider.CHATGPT -> false
        LlmProvider.ON_PHONE -> store.contains("added." + provider.id) && OnPhoneModels(context).ready(model(provider))
        LlmProvider.CUSTOM -> baseUrl(provider).isNotEmpty()
        else -> hasKey(provider)
    }

    val ready get() = isSetUp(provider)

    /** The AIs to use, in order, or null for ChatGPT's own Skydive. */
    fun plan(): LlmPlan? {
        val chosen = provider
        if (chosen == LlmProvider.CHATGPT) return null
        val main = config(chosen)
        return LlmPlan(if (autoSwitch) listOf(main) + backups(main) else listOf(main), autoSwitch)
    }

    /** What takes over when Skydive's own limit is reached. */
    fun afterSkydive(): LlmPlan? {
        if (!autoSwitch) return null
        return backups(null).takeIf { it.isNotEmpty() }?.let { LlmPlan(it, true) }
    }

    // In the order the user added them, with the slower models on their own devices last.
    private fun backups(main: LlmConfig?) = LlmProvider.entries.filter { it != main?.provider && isSetUp(it) }.map(::config)
        .sortedWith(compareBy({ it.isLocal }, { store.getLong("added." + it.provider.id, 0) }))
        // Someone who chose a private model did not agree to send the screen to a company.
        .filter { main?.isLocal != true || it.isLocal }

    override fun until(name: String) = store.getLong("rest.$name", 0)
    override fun rest(name: String, until: Long) = store.edit().putLong("rest.$name", until).apply()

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
