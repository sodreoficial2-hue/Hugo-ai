package br.drael.hugo.core.probe

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Identificação automática do hardware (GT3 e genéricos).
 * Lê props do sistema, sysfs, Vulkan (JNI) e sensores; registra JSON persistente para o
 * roteador híbrido e o servidor (telemetria autorizada).
 */
class HwProbe(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _relatorio = MutableStateFlow<HardwareReport?>(null)

    data class HardwareReport(
        val fabricante: String, val modelo: String, val fingerprint: String,
        val abis: Array<String>, val androidRelease: String, val androidSdk: Int,
        val patchSeguranca: String, val socModel: String, val boardPlatform: String,
        val ramTotalMB: Long, val ramLivreMB: Long, val cpus: Int,
        val freqMaxGHz: List<Double>, val gpuRenderer: String, val vulkan: String,
        val npuBibliotecas: List<String>, val storageInternoGB: Double,
        val storageExternoGB: Double, val bateriaNivel: Int, val bateriaSaude: Int,
        val bateriaTemperaturaC: Double, val resolucao: String, val dpi: Int
    )

    val relatorio get() = _relatorio.value
    val fluxoRelatorio = _relatorio

    suspend fun coletarERegistrar(): HardwareReport? = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val b = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryLevel = try { b.getIntProperty(4) /* BATTERY_PROPERTY_CAPACITY */ } catch (e: Exception) { -1 }
        val batIntent = try { ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) } catch (e: Exception) { null }
        val batteryHealth = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val batteryTemp = try { b.getIntProperty(2) /* BATTERY_PROPERTY_TEMPERATURE */ / 10.0 } catch (e: Exception) { 0.0 }

        val freqs = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { i ->
            File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").let { f ->
                try { f.readText().trim().toLongOrNull()?.div(1_000_000.0) } catch (e: Exception) { null }
            }
        }.distinct().sortedDescending()

        val storage = { dir: File ->
            try {
                val s = StatFs(dir.path)
                (s.totalBytes.toDouble() / 1024 / 1024 / 1024)
            } catch (e: Exception) { 0.0 }
        }

        val npu = mutableListOf<String>()
        for (base in listOf("/vendor/lib64", "/odm/lib64", "/system/lib64")) {
            val dir = File(base)
            try {
                dir.listFiles()?.filter {
                    it.name.startsWith("libQNN") || it.name.startsWith("libsnpe") ||
                        it.name == "libOpenCL.so" || it.name.contains("hexagon")
                }?.mapTo(npu) { "$base/${it.name}" }
            } catch (e: Exception) { /* sem permissão — normal sem root */ }
        }

        val dm = DisplayMetrics().also { m -> ctx.resources.displayMetrics.let { m.apply(it) } }

        val rep = HardwareReport(
            fabricante = Build.MANUFACTURER, modelo = Build.MODEL, fingerprint = Build.FINGERPRINT,
            abis = Build.SUPPORTED_ABIS, androidRelease = Build.VERSION.RELEASE,
            androidSdk = Build.VERSION.SDK_INT, patchSeguranca = Build.VERSION.SECURITY_PATCH,
            socModel = prop("ro.soc.model"), boardPlatform = prop("ro.board.platform"),
            ramTotalMB = mi.totalMem / 1048576, ramLivreMB = mi.availMem / 1048576,
            cpus = Runtime.getRuntime().availableProcessors(), freqMaxGHz = freqs,
            gpuRenderer = prop("ro.gfx.backend"), vulkan = Native.vulkanInfo(),
            npuBibliotecas = npu.take(12),
            storageInternoGB = storage(File(Environment.getDataDirectory())),
            storageExternoGB = storage(File(ctx.getExternalFilesDir(null)?.path ?: "/sdcard")),
            bateriaNivel = batteryLevel, bateriaSaude = batteryHealth, bateriaTemperaturaC = batteryTemp,
            resolucao = "${dm.widthPixels}x${dm.heightPixels}", dpi = dm.densityDpi
        )
        registrar(rep)
        rep
    } catch (e: Exception) { null }

    private fun registrar(rep: HardwareReport) {
        _relatorio.value = rep
        try {
            File(ctx.filesDir, "hw_probe.json").writeText(json(rep).toString(2))
        } catch (e: Exception) { /* não fatal */ }
    }

    fun resumoTexto(): String {
        val r = _relatorio.value ?: return "telemetria em coleta..."
        return buildString {
            appendLine("APARELHO AUTODETECTADO")
            appendLine("${r.fabricante} ${r.modelo} · SoC ${r.socModel.ifEmpty { r.boardPlatform }}")
            appendLine("Android ${r.androidRelease} (SDK ${r.androidSdk}) · patch ${r.patchSeguranca}")
            appendLine("RAM ${r.ramTotalMB / 1024} GB (livre agora: ${r.ramLivreMB / 1024})")
            appendLine("CPU ${r.cpus} núcleos · clusters até ${r.freqMaxGHz.joinToString { "%.2f".format(it) }} GHz")
            appendLine("Vulkan: ${r.vulkan.ifEmpty { "indisponível"} }")
            if (r.npuBibliotecas.isNotEmpty()) appendLine("NPU/aceleradores: ${r.npuBibliotecas.size} libs (${r.npuBibliotecas.first()}, …)")
            appendLine("Armazenamento interno ${"%.1f".format(r.storageInternoGB)} GB · externo ${"%.1f".format(r.storageExternoGB)} GB")
            appendLine("Bateria ${r.bateriaNivel}% · ${r.bateriaTemperaturaC}°C")
        }
    }

    fun telemetriaParaServidor(): JSONObject {
        val r = relatorio ?: return JSONObject()
        return json(r)
    }

    private fun json(r: HardwareReport) = JSONObject().apply {
        put("fabricante", r.fabricante); put("modelo", r.modelo); put("fingerprint", r.fingerprint)
        put("abis", r.abis.toList()); put("android", r.androidRelease); put("sdk", r.androidSdk)
        put("patch", r.patchSeguranca); put("soc", r.socModel); put("platform", r.boardPlatform)
        put("ram_total_mb", r.ramTotalMB); put("ram_livre_mb", r.ramLivreMB); put("cpus", r.cpus)
        put("freq_max_ghz", r.freqMaxGHz.map { it.toFloat() })
        put("vulkan", r.vulkan); put("npu_libs", r.npuBibliotecas)
        put("storage_interno_gb", r.storageInternoGB); put("storage_externo_gb", r.storageExternoGB)
        put("bateria", r.bateriaNivel); put("bateria_temp_c", r.bateriaTemperaturaC)
    }

    private fun prop(chave: String): String =
        try {
            val c = Class.forName("android.os.SystemProperties")
            val m = c.getMethod("get", String::class.java)
            @Suppress("UNCHECKED_CAST") (m.invoke(null, chave) as? String) ?: ""
        } catch (e: Exception) { "" }

    object Native {
        init { try { System.loadLibrary("hugo_native") } catch (e: Throwable) {} }
        @JvmStatic
        external fun vulkanInfo(): String
    }
}
