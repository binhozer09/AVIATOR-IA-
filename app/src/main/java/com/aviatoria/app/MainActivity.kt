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
import android.webkit.JavascriptInterface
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
    private var domReadingEnabled = true
    private var lastDomMultipliers: List<String>? = null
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


    private fun actionButton(label: String, color: Int, action: () -> Unit): Button {
        val density = resources.displayMetrics.density
        val shape = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 16f * density
            setColor(color)
            setStroke((1.2f * density).roundToInt(), Color.argb(95, 255, 255, 255))
        }
        val ripple = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.argb(55, 255, 255, 255)),
            shape, null
        )
        return Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            letterSpacing = 0.035f
            setTextColor(white)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = (54 * density).roundToInt()
            setPadding((18*density).roundToInt(), 0, (18*density).roundToInt(), 0)
            background = ripple
            stateListAnimator = null
            elevation = 5f * density
            setOnClickListener { action() }
        }
    }
\n    private fun baseScreen(): LinearLayout {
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
        page.addView(label("Leitura automática do conteúdo do site aberto no WebView. Não grava a tela."))
        val captureStatus = card(prefs.getString("capture_status", "Leitor do site pronto.") ?: "Leitura automática desligada.")
        page.addView(captureStatus, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        page.addView(card(prefs.getString("auto_pattern_status", "A análise automática começará após reconhecer novas rodadas.") ?: "A análise automática começará após reconhecer novas rodadas."), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        val capture = Button(this).apply {
            text = "ATIVAR LEITURA DO SITE"
            setTextColor(white); setBackgroundColor(green)
            setOnClickListener { domReadingEnabled = true; webView?.let { installDomReader(it) }; captureStatus.text = "Leitor do site ativado." }
        }
        page.addView(capture, LinearLayout.LayoutParams(-1, 50).apply { bottomMargin = 6 })
        val stopCapture = Button(this).apply {
            text = "PARAR LEITURA DO SITE"
            setTextColor(white); setBackgroundColor(Color.DKGRAY)
            setOnClickListener { domReadingEnabled = false; captureStatus.text = "Leitor do site pausado." }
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
            created.addJavascriptInterface(DomBridge(), "AviatorDOM")
            created.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    installDomReader(view)
                }
            }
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
            text = "Leitor do site aguardando os multiplicadores."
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
            setTextColor(white); background = rounded(red, 14); setOnClickListener { domReadingEnabled = true; webView?.let { installDomReader(it) }; overlayStatus?.text = "Leitor do site ativado." }
        }, LinearLayout.LayoutParams(0, 48, 1f).apply { rightMargin = 5 })
        actions.addView(Button(this).apply {
            text = "■  PARAR"; textSize = 11f; isAllCaps = false
            setTextColor(white); background = rounded(Color.rgb(61, 69, 84), 14)
            setOnClickListener {
                domReadingEnabled = false
                overlayStatus?.text = "Leitor do site pausado."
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

    private fun installDomReader(view: WebView) {
        if (!domReadingEnabled) return
        val script = """(function(){
          if(window.__aviatorDomReaderInstalled)return;
          window.__aviatorDomReaderInstalled=true;
          var last='';
          function readCandidate(root){
            var re=/([0-9]{1,5}(?:[.,][0-9]{1,2})?)\\s*x\\b/gi;
            var text=root.innerText||root.textContent||'',m,vals=[];
            while((m=re.exec(text))!==null){
              var v=Number(m[1].replace(',','.'));
              if(isFinite(v)&&v>=1&&v<=100000) vals.push(v.toFixed(2));
            }
            return vals;
          }
          function scan(){
            try{
              var roots=Array.from(document.querySelectorAll('div,ul,ol,section,article,li'));
              var best=null,bestScore=Infinity,bestVals=[];
              roots.forEach(function(el){
                var t=el.innerText||'';
                if(t.length<12||t.length>900)return;
                var vals=readCandidate(el);
                if(vals.length<3)return;
                var score=t.length + Math.abs(vals.length-12)*8;
                if(score<bestScore){best=el;bestScore=score;bestVals=vals;}
              });
              if(!best){
                document.querySelectorAll('iframe').forEach(function(frame){
                  try{var d=frame.contentDocument;if(d){var candidates=Array.from(d.querySelectorAll('div,ul,ol,section,li'));candidates.forEach(function(el){var t=el.innerText||'';var vals=readCandidate(el);if(t.length>=12&&t.length<=900&&vals.length>=3&&t.length<bestScore){best=el;bestScore=t.length;bestVals=vals;}});}}catch(e){}
                });
              }
              var payload=JSON.stringify(bestVals.slice(-40));
              if(payload!==last){last=payload;if(window.AviatorDOM)AviatorDOM.onMultipliers(payload);}
            }catch(e){}
          }
          scan();
          if(document.documentElement)new MutationObserver(scan).observe(document.documentElement,{subtree:true,childList:true,characterData:true});
          setInterval(scan,1500);
        })();"""
        view.evaluateJavascript(script, null)
    }

    private inner class DomBridge {
        @JavascriptInterface fun onMultipliers(json: String) { runOnUiThread { acceptDomMultipliers(json) } }
    }

    private fun acceptDomMultipliers(json: String) {
        if (!domReadingEnabled) return
        val current = try { val a=JSONArray(json); (0 until a.length()).map { String.format(Locale.US, "%.2f", a.getDouble(it)) } } catch (_: Exception) { return }
        if (current.isEmpty()) return
        val previous = lastDomMultipliers
        lastDomMultipliers = current
        if (previous == null) { prefs.edit().putString("capture_status", "Faixa localizada no conteúdo da página; aguardando novas velas.").apply(); return }
        var overlap = minOf(previous.size, current.size)
        while (overlap > 0 && previous.takeLast(overlap) != current.take(overlap)) overlap--
        val additions = if (overlap > 0) current.drop(overlap) else if (current.lastOrNull() != previous.lastOrNull()) listOf(current.last()) else emptyList()
        additions.forEach { raw ->
            val value = raw.toDoubleOrNull() ?: return@forEach
            if (history.lastOrNull() != value) {
                history.add(value); if (history.size > 500) history.removeAt(0); saveHistory()
                val recent = history.takeLast(20)
                val found = hasSimilarDomSequence(history)
                val now = System.currentTimeMillis()
                val editor = prefs.edit().putString("capture_status", "Vela coletada do site: " + fmt(value) + "x.").putLong("auto_last_seen", now)
                    .putString("auto_pattern_status", "Amostra de " + recent.size + " velas; " + recent.count { it >= 3.0 } + " chegaram a 3,00x ou mais. Estatística histórica, não previsão.")
                    .putBoolean("pattern_banner_active", false).putLong("pattern_banner_until", 0L)
                if (found) editor.putString("pattern_banner_message", "PADRÃO HISTÓRICO DETECTADO")
                    .putString("pattern_banner_last_candle", fmt(value) + "x")
                    .putString("pattern_banner_note", "Sequência semelhante no histórico; não prevê a próxima rodada.")
                    .putBoolean("pattern_banner_active", true).putLong("pattern_banner_until", now + 45000L)
                editor.apply()
            }
        }
        refreshGameOverlay()
    }

    private fun hasSimilarDomSequence(values: List<Double>): Boolean {
        if (values.size < 8) return false
        fun band(v: Double) = when { v < 2 -> 0; v < 3 -> 1; v < 5 -> 2; v < 10 -> 3; else -> 4 }
        val current = values.takeLast(3).map(::band)
        for (i in 0 until values.size - 5) if (values.subList(i, i + 3).map(::band) == current) return true
        return false
    }

    private fun refreshGameOverlay() {
        if (selected != "bet") return
        overlayStatus?.text = prefs.getString("capture_status", "Leitor do site aguardando os multiplicadores.")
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
