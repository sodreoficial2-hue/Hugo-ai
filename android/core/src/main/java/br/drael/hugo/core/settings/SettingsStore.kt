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

    private val secretPrefs: SharedPreferences? by lazy {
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
            null
        }
    }

    private val prefs: SharedPreferences get() = secretPrefs ?: ctx.getSharedPreferences("hugo_settings_plain", Context.MODE_PRIVATE)
    private fun secret(k: String): String {
        val secure = secretPrefs ?: return ""
        val old = ctx.getSharedPreferences("hugo_settings_plain", Context.MODE_PRIVATE)
        if (old.contains(k)) {
            val copied = secure.contains(k) || secure.edit().putString(k, old.getString(k, "")).commit()
            if (copied) old.edit().remove(k).apply()
        }
        return secure.getString(k, "").orEmpty()
    }
    private fun saveSecret(k: String, v: String) {
        checkNotNull(secretPrefs) { "Armazenamento seguro indisponível." }.edit().putString(k, v).apply()
    }
    // Um único valor persistido representa seleção e consentimento.
    // A seleção legada sem consentimento precisa de confirmação na tela inicial.
    private val estado by lazy {
        val anterior = prefs.getString("modo","automatico").orEmpty()
        val selecionado = when (anterior) { "local" -> "local"; "remoto","manual" -> "remoto"; else -> "automatico" }
        val legado = if (selecionado == "local" || prefs.getBoolean("nuvem_pedido",false)) selecionado else "pendente_" + selecionado
        val valor = prefs.getString("processamento_v27",null) ?: legado.also {
            prefs.edit().putString("processamento_v27",it).apply()
        }
        kotlinx.coroutines.flow.MutableStateFlow(valor)
    }
    val consentimento: kotlinx.coroutines.flow.StateFlow<String> get() = estado
    val permiteNuvem: Boolean get() = estado.value in setOf("automatico","remoto")
    private fun gravarEstado(v: String) {
        check(prefs.edit().putString("processamento_v27",v).commit())
        estado.value = v
        fluxoModo.value = v.removePrefix("pendente_")
    }
    fun autorizarModo() {
        val valor = estado.value
        if (valor.startsWith("pendente_")) gravarEstado(valor.removePrefix("pendente_"))
    }
    /** Chave que o dono confirmou ser de plano gratuito, por provedor (sobrevive ao reinício). */
    fun planoGratuitoConfirmado(id: String) = secret("plano_gratis_$id")
    fun confirmarPlanoGratuito(id: String, chave: String) = saveSecret("plano_gratis_$id", chave)
    var compartilharHistorico: Boolean
        get() = prefs.getBoolean("nuvem_historico", false)
        set(v) { prefs.edit().putBoolean("nuvem_historico",v).apply() }
    var manual: String
        get() = prefs.getString("provedor_manual", "").orEmpty()
        set(v) { prefs.edit().putString("provedor_manual",v).apply() }

    var modoResposta: String
        get() = prefs.getString("modo_resposta", "Automático") ?: "Automático"
        set(v) { prefs.edit().putString("modo_resposta", v).apply() }

    // ---- Provedor remoto (API compatível com OpenAI) ----
    var provedorUrl: String
        get() = prefs.getString("prov_url", "").orEmpty()
        set(v) { prefs.edit().putString("prov_url", v).apply() }

    var provedorChave: String
        get() = secret("prov_key")
        set(v) { saveSecret("prov_key", v) }

    var provedorModelo: String
        get() = prefs.getString("prov_model", "gpt-4o-mini").orEmpty()
        set(v) { prefs.edit().putString("prov_model", v).apply() }

    /** local | remoto | automatico */
    private val fluxoModo by lazy { kotlinx.coroutines.flow.MutableStateFlow(modoProcessamento) }
    val processamento: kotlinx.coroutines.flow.StateFlow<String> get() = fluxoModo
    fun rotuloProcessamento(v: String) = when(v) {
        "remoto" -> "Somente nuvem"
        "local" -> "Somente local"
        "manual" -> "Manual"
        "economia" -> "Economia máxima"
        else -> "Automático"
    }

    var modoProcessamento: String
        get() = estado.value.removePrefix("pendente_")
        set(v) {
            require(v in setOf("local","remoto","automatico"))
            gravarEstado(if (v == "local" || permiteNuvem) v else "pendente_" + v)
        }

    /** Rede de provedores (JSON). Cada item: id, nome, url, modelo, chave, ativo, prioridade. */
    var provedoresJson: String
        get() = secret("prov_list")
        set(v) { saveSecret("prov_list", v) }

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
