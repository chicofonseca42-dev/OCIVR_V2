package pt.ocivr.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val sheetUrl      = "https://docs.google.com/spreadsheets/d/e/2PACX-1vSW12c1Df2sJq9F1vyWfBlnbVzcYhLBuzIG9CruJiTjwCxWaHO8UOYj11KX3hnGRn-yejD-r5dbe_X2/pub?gid=0&single=true&output=csv"
    private val sheetUrlMovel = "https://docs.google.com/spreadsheets/d/e/2PACX-1vTOTDRMPpRIaj-TZCXRtO_2bZhnqdFxyua9ZvKdlG5tZ12PYHKxXfWcxKItuM4HUxJMl4mqjRaol7i_/pub?gid=1608582643&single=true&output=csv"
    private val sheetUrlSiresp = "https://docs.google.com/spreadsheets/d/e/2PACX-1vTOTDRMPpRIaj-TZCXRtO_2bZhnqdFxyua9ZvKdlG5tZ12PYHKxXfWcxKItuM4HUxJMl4mqjRaol7i_/pub?gid=293131231&single=true&output=csv"
    private val sheetUrlFixa  = "https://docs.google.com/spreadsheets/d/e/2PACX-1vTOTDRMPpRIaj-TZCXRtO_2bZhnqdFxyua9ZvKdlG5tZ12PYHKxXfWcxKItuM4HUxJMl4mqjRaol7i_/pub?gid=836241093&single=true&output=csv"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 📅 Calendário dinâmico
        val cal = Calendar.getInstance()
        val mes = SimpleDateFormat("MMM", Locale("pt")).format(cal.time).uppercase()
        val dia = SimpleDateFormat("dd", Locale("pt")).format(cal.time)
        findViewById<TextView>(R.id.txtMesIcone).text = mes
        findViewById<TextView>(R.id.txtDiaIcone).text = dia

        // 🔄 Atualizar bases em background
        atualizarBasesBackground()

        // 🛡️ Agendar Lembretes de Prevenção em segundo plano (WorkManager)
        agendarVerificacaoPrevencao()

        // ⚙️ Configurações
        click(R.id.btnConfiguracoes) {
            startActivity(Intent(this, ConfiguracoesActivity::class.java))
        }

        // 🎉 Mensagem de Boas-Vindas (apenas na 1ª vez que a app é aberta)
        verificarMensagemBoasVindas()

        // 📅 Semana Atual
        click(R.id.cardSemanaAtual) {
            startActivity(Intent(this, AgendamentosTesteActivity::class.java))
        }

        // 🌐 Todos os Sites
        click(R.id.cardTodosSites) { startActivity(Intent(this, TodosSitesActivity::class.java)) }

        // 📋 Cadastro
        click(R.id.cardCadastro) { startActivity(Intent(this, CadastroActivity::class.java)) }

        // 🔗 Circuitos
        click(R.id.cardCircuitos) { startActivity(Intent(this, PesquisaActivity::class.java)) }

        // 🛡️ Prevenção
        click(R.id.cardPrevencao) { startActivity(Intent(this, PrevencaoActivity::class.java)) }

        // 💻 CPL Web (abre dentro da app com login automático)
        click(R.id.cardCplWeb) { abrirNoApp("http://10.18.25.100:91/Index.aspx", "CPL Web") }

        // 📡 RETA/SGA (continua no browser)
        click(R.id.cardRetaSga) { abrirUrl("http://sga.telecom.pt/cgi-bin/sgaffm.cgi/SDA1?&SZ=10&ALM=Lista+de+Alarmes") }

        // 📱 SouMEO (abre dentro da app com login automático)
        click(R.id.cardSouMeo) { abrirNoApp("https://eu.telecom.pt/irj/portal", "SouMEO") }

        // 📈 Agendamentos
        click(R.id.cardAgendamentos) { abrirUrl("https://docs.google.com/spreadsheets/d/1KeKZLjFo_6ufzfV2Baip__Of_0nj1BnjbwHAz1NR4ec/edit?gid=1804031589#gid=1804031589") }
    }

    // ─────────────────────────────────────────
    // Atualiza as 4 bases em background
    // ─────────────────────────────────────────
    private fun atualizarBasesBackground() {
        val bases = listOf(
            sheetUrl       to "base_cache.csv",
            sheetUrlMovel  to "rede_movel_cache.csv",
            sheetUrlSiresp to "rede_siresp_cache.csv",
            sheetUrlFixa   to "rede_fixa_cache.csv"
        )
        val client = OkHttpClient()
        var concluido = 0
        for (base in bases) {
            val request = Request.Builder().url(base.first).build()
            client.newCall(request).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val body = response.body?.string()
                    if (body != null) {
                        openFileOutput(base.second, MODE_PRIVATE).use { it.write(body.toByteArray()) }
                        val nomeTabela = when (base.second) {
                            "base_cache.csv" -> AppDatabase.TABELA_CIRCUITOS
                            "rede_movel_cache.csv" -> AppDatabase.TABELA_MOVEL
                            "rede_siresp_cache.csv" -> AppDatabase.TABELA_SIRESP
                            "rede_fixa_cache.csv" -> AppDatabase.TABELA_FIXA
                            else -> ""
                        }
                        if (nomeTabela.isNotEmpty()) {
                            AppDatabase.getInstance(this@MainActivity).guardarTabelaGenerica(nomeTabela, body.lines())
                        }
                    }
                    concluido++
                    if (concluido == bases.size) {
                        val data = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
                        getSharedPreferences("config", MODE_PRIVATE).edit().putString("ultima_atualizacao", data).apply()
                    }
                }
            })
        }
    }

    // ─────────────────────────────────────────
    // Clique com vibração
    // ─────────────────────────────────────────
    private fun click(id: Int, acao: () -> Unit) {
        findViewById<View>(id).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            acao()
        }
    }

    // ─────────────────────────────────────────
    // Abrir URL no browser
    // ─────────────────────────────────────────
    private fun abrirUrl(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    // ─────────────────────────────────────────
    // Agendar verificação automática de prevenção
    // ─────────────────────────────────────────
    private fun agendarVerificacaoPrevencao() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()

        val workRequest = androidx.work.PeriodicWorkRequestBuilder<PrevencaoWorker>(
            12, java.util.concurrent.TimeUnit.HOURS
        ).setConstraints(constraints).build()

        androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "PrevencaoCheckWork",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    // ─────────────────────────────────────────
    // Abrir URL dentro da app (WebView com login automático)
    // ─────────────────────────────────────────
    private fun abrirNoApp(url: String, titulo: String = "") {
        startActivity(Intent(this, WebViewActivity::class.java).apply {
            putExtra("url", url)
            if (titulo.isNotEmpty()) putExtra("titulo", titulo)
        })
    }

    override fun onResume() {
        super.onResume()
        verificarDestaquePrevencao()
    }

    private fun verificarDestaquePrevencao() {
        val cardPrevencao = findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardPrevencao) ?: return
        val txtBadgePrevencao = findViewById<TextView>(R.id.txtBadgePrevencao)

        val prefsConfig = getSharedPreferences("config", MODE_PRIVATE)
        val modoTeste = prefsConfig.getBoolean("simular_prevencao_teste", false)

        val (userNet, _) = Credenciais.obter(this)
        val prefsCache = getSharedPreferences("prevencao_cache", MODE_PRIVATE)
        val nomePrevencaoCache = prefsCache.getString("nome", "") ?: ""

        val userLower = userNet.lowercase().trim()
        val prevLower = nomePrevencaoCache.lowercase().trim()

        val ehMesmoTecnico = userLower.isNotEmpty() && prevLower.isNotEmpty() &&
                (prevLower.contains(userLower) || userLower.contains(prevLower))

        if (modoTeste || ehMesmoTecnico) {
            cardPrevencao.strokeColor = android.graphics.Color.parseColor("#00E676")
            cardPrevencao.strokeWidth = dpToPx(3.5f)
            txtBadgePrevencao?.visibility = View.VISIBLE
        } else {
            cardPrevencao.strokeColor = android.graphics.Color.parseColor("#4DD0E1")
            cardPrevencao.strokeWidth = dpToPx(1.5f)
            txtBadgePrevencao?.visibility = View.GONE
        }
    }

    private fun dpToPx(dp: Float): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private fun verificarMensagemBoasVindas() {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val jaViu = prefs.getBoolean("viu_mensagem_2027_v2", false)
        if (!jaViu) {
            prefs.edit().putBoolean("viu_mensagem_2027_v2", true).apply()
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🎉 OCIVR")
                .setMessage("Bom 2027\nSejam Felizes")
                .setPositiveButton("Obrigado! 🚀") { dialog, _ ->
                    dialog.dismiss()
                }
                .setCancelable(false)
                .show()
        }
    }
}