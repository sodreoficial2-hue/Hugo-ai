package br.drael.hugo.core.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Configurações persistentes do Hugo AI.
 * Credenciais (chave do provedor remoto) ficam criptografadas com
 * EncryptedSharedPreferences (Keystore). Se o provedor criptográfico
 * falhar em algum aparelho, cai para preferências comuns sem quebrar o app.
 */
class SettingsStore(private val ctx: Context) {

    private val prefs: SharedPreferences by lazy {
        try {
            val mk = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                ctx,
                "hugo_settings",
                mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            ctx.getSharedPreferences("hugo_settings_plain", Context.MODE_PRIVATE)
        }
    }

    var modoResposta: String
        get() = prefs.getString("modo_resposta", "Automático") ?: "Automático"
        set(v) { prefs.edit().putString("modo_resposta", v).apply() }

    // ---- Provedor remoto (API compatível com OpenAI) ----
    var provedorUrl: String
        get() = prefs.getString("prov_url", "").orEmpty()
        set(v) { prefs.edit().putString("prov_url", v).apply() }

    var provedorChave: String
        get() = prefs.getString("prov_key", "").orEmpty()
        set(v) { prefs.edit().putString("prov_key", v).apply() }

    var provedorModelo: String
        get() = prefs.getString("prov_model", "gpt-4o-mini").orEmpty()
        set(v) { prefs.edit().putString("prov_model", v).apply() }

    /** local | remoto | automatico */
    var modoProcessamento: String
        get() = prefs.getString("modo", "automatico").orEmpty()
        set(v) { prefs.edit().putString("modo", v).apply() }

    /** Rede de provedores (JSON). Cada item: id, nome, url, modelo, chave, ativo, prioridade. */
    var provedoresJson: String
        get() = prefs.getString("prov_list", "").orEmpty()
        set(v) { prefs.edit().putString("prov_list", v).apply() }

    // ---- Acessibilidade ----
    var temaEscuro: Boolean
        get() = prefs.getBoolean("tema_escuro", true)
        set(v) { prefs.edit().putBoolean("tema_escuro", v).apply() }

    var altoContraste: Boolean
        get() = prefs.getBoolean("alto_contraste", false)
        set(v) { prefs.edit().putBoolean("alto_contraste", v).apply() }

    /** Escala da tipografia (1.0 = padrão). */
    var escalaTexto: Float
        get() = prefs.getFloat("escala_texto", 1f)
        set(v) { prefs.edit().putFloat("escala_texto", v).apply() }

    /** Escala do tamanho dos elementos de toque (1.0 = padrão). */
    var tamanhoElementos: Float
        get() = prefs.getFloat("tamanho_elementos", 1f)
        set(v) { prefs.edit().putFloat("tamanho_elementos", v).apply() }
}
