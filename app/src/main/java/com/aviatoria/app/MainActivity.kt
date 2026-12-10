package com.aviatoria.app

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import android.graphics.Color
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("aviator_stats", Context.MODE_PRIVATE) }
    private val history = mutableListOf<Double>()
    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private var selected = "bet"
    private var webView: WebView? = null
    private val overlayHandler = Handler(Looper.getMainLooper())
    private var overlayStatus: TextView? = null
    private var overlayLatest: TextView? = null
    private var overlayStats: TextView? = null
    private var overlayBanner: TextView? = null
    private val overlayRefreshTask = object : Runnable { override fun run() { refreshGameOverlay(); if (selected == "bet") overlayHandler.postDelayed(this, 500) } }
    private val captureRequestCode = 836
    private val bg = Color.rgb(12, 16, 25)
    private val panel = Color.rgb(25, 32, 46)
    private val red = Color.rgb(235, 54, 70)
    private val green = Color.rgb(43, 190, 125)
    private val white = Color.WHITE
    private val muted = Color.rgb(165, 176, 193)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadHistory()
        buildShell()
        showBet()
    }

    private fun loadHistory() {
        try {
            val arr = JSONArray(prefs.getString("history", "[]"))
            for (i in 0 until arr.length()) history.add(arr.getDouble(i))
        } catch (_: Exception) { history.clear() }
    }

    private fun saveHistory() {
        val arr = JSONArray()
        history.forEach { arr.put(it) }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun buildShell() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        val header = TextView(this).apply {
            text = "AVIATOR IA"; textSize = 22f; setTextColor(white); gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 18, 16, 18); setBackgroundColor(Color.rgb(18, 23, 35))
        }
        root.addView(header)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.rgb(18,23,35)) }
        nav.addView(navButton("SITE 836BET") { selected = "bet"; showBet() }, LinearLayout.LayoutParams(0, 58, 1f))
        nav.addView(navButton("ANALISADOR") { selected = "analyzer"; showAnalyzer() }, LinearLayout.LayoutParams(0, 58, 1f))
        root.addView(nav)
        setContentView(root)
    }

    private fun navButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; setTextColor(white); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { action() }
    }

    private fun baseScreen(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 20); setBackgroundColor(bg)
        }
    }

    private fun title(text: String) = TextView(this).apply {
        this.text = text; textSize = 20f; setTextColor(white); setPadding(0, 4, 0, 12)
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(muted); setPadding(0, 5, 0, 5)
    }

    private fun card(text: String): TextView = TextView(this).apply {
        this.text = text; textSize = 15f; setTextColor(white); setPadding(14, 14, 14, 14)
        setBackgroundColor(panel)
    }

    private fun showAnalyzer() {
        history.clear()
        loadHistory()
        content.removeAllViews()
        val page = baseScreen()
        page.addView(title("Análise estatística"))
        page.addView(label("Leitura visual automática da faixa superior do jogo. A captura exige autorização do Android."))
        val captureStatus = card(prefs.getString("capture_status", "Leitura automática desligada.") ?: "Leitura automática desligada.")
        page.addView(captureStatus, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        page.addView(card(prefs.getString("auto_pattern_status", "A análise automática começará após reconhecer novas rodadas.") ?: "A análise automática começará após reconhecer novas rodadas."), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        val capture = Button(this).apply {
            text = "ATIVAR LEITURA AUTOMÁTICA"
            setTextColor(white); setBackgroundColor(green)
            setOnClickListener {
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                @Suppress("DEPRECATION") startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
            }
        }
        page.addView(capture, LinearLayout.LayoutParams(-1, 50).apply { bottomMargin = 6 })
        val stopCapture = Button(this).apply {
            text = "PARAR LEITURA AUTOMÁTICA"
            setTextColor(white); setBackgroundColor(Color.DKGRAY)
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenAnalyzerService::class.java).setAction(ScreenAnalyzerService.ACTION_STOP))
                captureStatus.text = "Solicitação para parar a leitura enviada."
            }
        }
        page.addView(stopCapture, LinearLayout.LayoutParams(-1, 46).apply { bottomMargin = 10 })
        val input = EditText(this).apply {
            hint = "Ex.: 2,45"; setHintTextColor(muted); setTextColor(white); textSize = 18f
            setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setPadding(14, 12, 14, 12); setBackgroundColor(panel)
        }
        page.addView(input, LinearLayout.LayoutParams(-1, 54))
        val add = Button(this).apply {
            text = "ADICIONAR RESULTADO"; setTextColor(white); setBackgroundColor(red)
            setOnClickListener {
                val value = input.text.toString().trim().replace(',', '.').toDoubleOrNull()
                if (value == null || value < 1.0 || value > 1_000_000.0) {
                    Toast.makeText(this@MainActivity, "Digite um multiplicador válido (mínimo 1,00x).", Toast.LENGTH_SHORT).show()
                } else {
                    history.add(value); if (history.size > 500) history.removeAt(0)
                    saveHistory(); input.text.clear(); showAnalyzer()
                    Toast.makeText(this@MainActivity, "Resultado registrado.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        page.addView(add, LinearLayout.LayoutParams(-1, 52).apply { topMargin = 10; bottomMargin = 10 })

        val analysisBox = card("Toque em ANALISAR PADRÕES para avaliar os resultados já registrados.")
        val analyze = Button(this).apply {
            text = "ANALISAR PADRÕES"
            setTextColor(white); setBackgroundColor(green)
            setOnClickListener {
                val sample = history.takeLast(20)
                val below2 = sample.count { it < 2.0 }
                val from2to5 = sample.count { it >= 2.0 && it < 5.0 }
                val from5 = sample.count { it >= 5.0 }
                val lowRate = if (sample.isEmpty()) 0 else (below2 * 100 / sample.size)
                val streak = sample.asReversed().takeWhile { it < 2.0 }.size
                val summary = if (sample.size < 5) {
                    "Poucos dados: registre pelo menos 5 rodadas para ver um resumo."
                } else {
                    "Últimas ${sample.size} rodadas:\\n" +
                    "• Abaixo de 2,00x: $below2 ($lowRate%)\\n" +
                    "• De 2,00x a 4,99x: $from2to5\\n" +
                    "• 5,00x ou mais: $from5\\n" +
                    "• Sequência atual abaixo de 2,00x: $streak"
                }
                analysisBox.text = "$summary\\n\\nMOMENTO DE JOGAR: NÃO É POSSÍVEL DETERMINAR. Esses dados descrevem o passado e não indicam quando a próxima rodada vai subir. Não há entrada segura ou previsão confiável."
            }
        }
        page.addView(analyze, LinearLayout.LayoutParams(-1, 52).apply { bottomMargin = 10 })
        page.addView(analysisBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 14 })

        val last = history.takeLast(100)
        val average = if (last.isEmpty()) 0.0 else last.average()
        val high = last.count { it >= 10.0 }
        val low = last.count { it < 2.0 }
        val stats = "Rodadas registradas: ${history.size}\nMédia das últimas 100: ${fmt(average)}x\nAbaixo de 2,00x: $low\nA partir de 10,00x: $high"
        page.addView(card(stats), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
        page.addView(title("Últimos resultados"))
        val recent = history.takeLast(30).asReversed()
        if (recent.isEmpty()) page.addView(label("Nenhum resultado registrado ainda."))
        else {
            val grid = TextView(this).apply {
                text = recent.mapIndexed { i, v -> "${i + 1}. ${fmt(v)}x" }.chunked(3).joinToString("\n") { it.joinToString("      ") }
                textSize = 15f; setTextColor(white); setPadding(14, 14, 14, 14); setBackgroundColor(panel)
            }
            page.addView(grid)
        }
        val clear = Button(this).apply {
            text = "LIMPAR HISTÓRICO"; setTextColor(white); setBackgroundColor(Color.DKGRAY)
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Apagar histórico?")
                    .setMessage("Todos os multiplicadores salvos neste aparelho serão removidos.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Apagar") { _, _ -> history.clear(); saveHistory(); showAnalyzer() }
                    .show()
            }
        }
        page.addView(clear, LinearLayout.LayoutParams(-1, 48).apply { topMargin = 14 })
        page.addView(label("Aviso: estatísticas históricas não preveem a próxima rodada. Cada rodada é independente."))
        val scroll = ScrollView(this); scroll.addView(page); content.addView(scroll)
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.2f", v)

    @SuppressLint("SetJavaScriptEnabled")
    private fun showBet() {
        content.removeAllViews()
        val web = webView ?: WebView(this).also { created ->
            webView = created
            created.settings.javaScriptEnabled = true
            created.settings.domStorageEnabled = true
            created.settings.javaScriptCanOpenWindowsAutomatically = true
            created.settings.setSupportMultipleWindows(false)
            created.settings.loadsImagesAutomatically = true
            created.settings.useWideViewPort = true
            created.settings.loadWithOverviewMode = true
            android.webkit.CookieManager.getInstance().setAcceptCookie(true)
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(created, true)
            created.webViewClient = WebViewClient()
            created.webChromeClient = WebChromeClient()
            created.loadUrl("https://www.836bet13.com/?id=290231265")
        }
        // Reutiliza a mesma página para preservar login, cookies e navegação.
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        val layer = FrameLayout(this)
        layer.addView(web, FrameLayout.LayoutParams(-1, -1))
        layer.addView(buildGameOverlay(), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        content.addView(layer, FrameLayout.LayoutParams(-1, -1))
        refreshGameOverlay()
        overlayHandler.removeCallbacks(overlayRefreshTask)
        overlayHandler.postDelayed(overlayRefreshTask, 700)
    }

    private fun buildGameOverlay(): View {
        val panelWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(245, 15, 20, 31))
                cornerRadius = 22f * resources.displayMetrics.density
                setStroke((1 * resources.displayMetrics.density).roundToInt(), Color.rgb(67, 77, 96))
            }
            elevation = 12f * resources.displayMetrics.density
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = "AVIATOR IA  •  ANALISADOR"; textSize = 13f; setTextColor(white); setTypeface(null, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(TextView(this).apply {
            text = "● AO VIVO"; textSize = 10f; setTextColor(green); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        panelWrap.addView(top)
        overlayBanner = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(Color.rgb(255, 245, 220))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(12, 11, 12, 11)
            background = rounded(Color.rgb(125, 79, 12), 12)
            visibility = View.GONE
        }
        panelWrap.addView(overlayBanner, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8; bottomMargin = 4 })
        overlayStatus = TextView(this).apply {
            text = "Leitura desligada — autorize a captura para começar."
            textSize = 11f; setTextColor(muted); setPadding(0, 5, 0, 8)
        }
        panelWrap.addView(overlayStatus)
        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 4, 0, 8) }
        val latestCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(12, 8, 8, 8); background = rounded(Color.rgb(32, 39, 54), 14)
        }
        latestCard.addView(TextView(this).apply { text = "ÚLTIMO MULTIPLICADOR"; textSize = 9f; setTextColor(muted) })
        overlayLatest = TextView(this).apply {
            text = "--.--x"; textSize = 23f; setTextColor(Color.rgb(255, 190, 75)); setTypeface(null, android.graphics.Typeface.BOLD)
        }
        latestCard.addView(overlayLatest)
        metrics.addView(latestCard, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6 })
        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(12, 8, 8, 8); background = rounded(Color.rgb(32, 39, 54), 14)
        }
        statsCard.addView(TextView(this).apply { text = "AMOSTRA RECENTE"; textSize = 9f; setTextColor(muted) })
        overlayStats = TextView(this).apply {
            text = "0 salvas  •  0/20 ≥ 3x"; textSize = 13f; setTextColor(white); setTypeface(null, android.graphics.Typeface.BOLD)
        }
        statsCard.addView(overlayStats)
        metrics.addView(statsCard, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 6 })
        panelWrap.addView(metrics)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "▶  ATIVAR LEITURA"; textSize = 11f; isAllCaps = false
            setTextColor(white); background = rounded(red, 14); setOnClickListener { requestScreenCapture() }
        }, LinearLayout.LayoutParams(0, 48, 1f).apply { rightMargin = 5 })
        actions.addView(Button(this).apply {
            text = "■  PARAR"; textSize = 11f; isAllCaps = false
            setTextColor(white); background = rounded(Color.rgb(61, 69, 84), 14)
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenAnalyzerService::class.java).setAction(ScreenAnalyzerService.ACTION_STOP))
                overlayStatus?.text = "Solicitação para parar a leitura enviada."
                overlayHandler.postDelayed({ refreshGameOverlay() }, 500)
            }
        }, LinearLayout.LayoutParams(0, 48, 0.72f).apply { leftMargin = 5 })
        panelWrap.addView(actions)
        panelWrap.addView(TextView(this).apply {
            text = "Padrões históricos são descritivos; não prevêem a próxima rodada."
            textSize = 9f; setTextColor(Color.rgb(135, 147, 166)); gravity = Gravity.CENTER; setPadding(0, 7, 0, 0)
        })
        return panelWrap
    }

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply { setColor(color); cornerRadius = radius * resources.displayMetrics.density }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION") startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
    }

    private fun refreshGameOverlay() {
        if (selected != "bet") return
        overlayStatus?.text = prefs.getString("capture_status", "Leitura desligada — autorize a captura para começar.")
        val arr = try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }
        val values = (0 until arr.length()).map { arr.optDouble(it, 0.0) }.filter { it >= 1.0 }
        overlayLatest?.text = values.lastOrNull()?.let { "${fmt(it)}x" } ?: "--.--x"
        val recent = values.takeLast(20)
        val high = recent.count { it >= 3.0 }
        overlayStats?.text = "${values.size} salvas  •  $high/20 ≥ 3x"
        val until = prefs.getLong("pattern_banner_until", 0L)
        val active = prefs.getBoolean("pattern_banner_active", false)
        if (active && until > System.currentTimeMillis()) {
            val message = prefs.getString("pattern_banner_message", "PADRÃO HISTÓRICO DETECTADO") ?: "PADRÃO HISTÓRICO DETECTADO"
            val candle = prefs.getString("pattern_banner_last_candle", "--.--x") ?: "--.--x"
            val note = prefs.getString("pattern_banner_note", "Análise histórica, não previsão.") ?: "Análise histórica, não previsão."
            val seconds = ((until - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
            overlayBanner?.text = "$message\nÚltima vela reconhecida: $candle\n$note\nExpira em ${seconds}s ou quando a próxima vela for reconhecida."
            overlayBanner?.visibility = View.VISIBLE
        } else {
            overlayBanner?.visibility = View.GONE
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequestCode) {
            if (resultCode == RESULT_OK && data != null) {
                val serviceIntent = Intent(this, ScreenAnalyzerService::class.java)
                    .putExtra(ScreenAnalyzerService.EXTRA_RESULT_CODE, resultCode)
                    .putExtra(ScreenAnalyzerService.EXTRA_RESULT_DATA, data)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
                Toast.makeText(this, "Leitura autorizada. Abra a aba SITE 836BET e deixe a faixa visível.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "A captura de tela não foi autorizada.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (selected == "bet" && webView?.canGoBack() == true) {
            webView?.goBack()
        } else if (selected == "analyzer") {
            selected = "bet"
            showBet()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        overlayHandler.removeCallbacks(overlayRefreshTask)
        (webView?.parent as? android.view.ViewGroup)?.removeView(webView)
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
