package pt.ocivr.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL

class PesquisaOLTActivity : AppCompatActivity() {

    private val sheetUrl = "https://docs.google.com/spreadsheets/d/1lypYvzgl7QElTDGvuXf0W4QN1R4sifce11WXNZGzID8/gviz/tq?tqx=out:json&sheet=EXPORT_OLT"
    private lateinit var db: AppDatabase
    private val PREF_HISTORICO = "historico_olt"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pesquisa_olt)

        db = AppDatabase.getInstance(this)

        val etPesquisa = findViewById<EditText>(R.id.etPesquisa)
        val btnPesquisar = findViewById<CardView>(R.id.btnPesquisar)

        atualizarHistoricoChips()
        sincronizarOltsBackground()

        etPesquisa.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                executarPesquisa(etPesquisa.text.toString().trim())
                true
            } else false
        }

        btnPesquisar.setOnClickListener {
            executarPesquisa(etPesquisa.text.toString().trim())
        }
    }

    private fun executarPesquisa(pesquisa: String) {
        if (pesquisa.isEmpty()) {
            Toast.makeText(this, "Introduz um valor", Toast.LENGTH_SHORT).show()
            return
        }

        val etPesquisa = findViewById<EditText>(R.id.etPesquisa)
        etPesquisa.setText(pesquisa)
        etPesquisa.setSelection(pesquisa.length)

        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etPesquisa.windowToken, 0)

        guardarHistorico(pesquisa)

        val container = findViewById<LinearLayout>(R.id.containerResultados)
        container.removeAllViews()

        CoroutineScope(Dispatchers.IO).launch {
            val resultadosLocais = db.pesquisarOLTs(pesquisa)

            withContext(Dispatchers.Main) {
                if (resultadosLocais.isNotEmpty()) {
                    for (r in resultadosLocais) {
                        container.addView(criarCard(r))
                    }
                    animarContainer(container)
                }
            }

            try {
                val resposta = URL(sheetUrl).readText()
                val json = resposta.substring(resposta.indexOf("{"), resposta.lastIndexOf("}") + 1)
                val tabela = JSONObject(json).getJSONObject("table")
                val linhas = tabela.getJSONArray("rows")

                val todasOlts = mutableListOf<Map<String, String>>()
                val resultadosMatching = mutableListOf<Map<String, String>>()

                for (i in 0 until linhas.length()) {
                    val linha = linhas.getJSONObject(i)
                    val celulas = linha.getJSONArray("c")

                    fun celula(index: Int): String {
                        return try {
                            celulas.optJSONObject(index)?.optString("v", "") ?: ""
                        } catch (e: Exception) { "" }
                    }

                    val olt = celula(0)
                    val acl = celula(1)

                    val itemMap = mapOf(
                        "OLT" to olt,
                        "ACL" to acl,
                        "SR" to celula(2),
                        "Débito" to celula(3),
                        "Interface SR" to celula(4),
                        "GECA" to celula(5),
                        "Localidade" to celula(6),
                        "LAT" to celula(7),
                        "LON" to celula(8),
                        "MAPS" to celula(9)
                    )

                    todasOlts.add(itemMap)

                    if (olt.contains(pesquisa, ignoreCase = true) ||
                        acl.contains(pesquisa, ignoreCase = true)) {
                        resultadosMatching.add(itemMap)
                    }
                }

                if (todasOlts.isNotEmpty()) {
                    db.guardarOLTs(todasOlts)
                }

                withContext(Dispatchers.Main) {
                    if (resultadosLocais.isEmpty()) {
                        if (resultadosMatching.isEmpty()) {
                            Toast.makeText(this@PesquisaOLTActivity, "Sem resultados", Toast.LENGTH_SHORT).show()
                        } else {
                            container.removeAllViews()
                            for (r in resultadosMatching) {
                                container.addView(criarCard(r))
                            }
                            animarContainer(container)
                        }
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (resultadosLocais.isEmpty()) {
                        Toast.makeText(this@PesquisaOLTActivity, "Sem resultados ou sem ligação", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun sincronizarOltsBackground() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val resposta = URL(sheetUrl).readText()
                val json = resposta.substring(resposta.indexOf("{"), resposta.lastIndexOf("}") + 1)
                val tabela = JSONObject(json).getJSONObject("table")
                val linhas = tabela.getJSONArray("rows")

                val todasOlts = mutableListOf<Map<String, String>>()

                for (i in 0 until linhas.length()) {
                    val linha = linhas.getJSONObject(i)
                    val celulas = linha.getJSONArray("c")

                    fun celula(index: Int): String {
                        return try {
                            celulas.optJSONObject(index)?.optString("v", "") ?: ""
                        } catch (e: Exception) { "" }
                    }

                    for (colIdx in 0 until minOf(15, celulas.length())) {
                        android.util.Log.d("OLT_COLUMNS", "Row $i, Col $colIdx: ${celula(colIdx)}")
                    }

                    todasOlts.add(mapOf(
                        "OLT" to celula(0),
                        "ACL" to celula(1),
                        "SR" to celula(2),
                        "Débito" to celula(3),
                        "Interface SR" to celula(4),
                        "GECA" to celula(5),
                        "Localidade" to celula(6),
                        "LAT" to celula(7),
                        "LON" to celula(8),
                        "MAPS" to celula(9)
                    ))
                }

                if (todasOlts.isNotEmpty()) {
                    db.guardarOLTs(todasOlts)
                }
            } catch (e: Exception) { }
        }
    }

    private fun guardarHistorico(termo: String) {
        if (termo.isBlank()) return
        val prefs = getSharedPreferences("historico_prefs", MODE_PRIVATE)
        val setAtual = prefs.getStringSet(PREF_HISTORICO, LinkedHashSet()) ?: LinkedHashSet()
        val novoSet = LinkedHashSet<String>()
        novoSet.add(termo)
        novoSet.addAll(setAtual.take(4))
        prefs.edit().putStringSet(PREF_HISTORICO, novoSet).apply()
    }

    private fun atualizarHistoricoChips() {
        val containerChips = findViewById<LinearLayout>(R.id.containerHistorico) ?: return
        containerChips.removeAllViews()

        val prefs = getSharedPreferences("historico_prefs", MODE_PRIVATE)
        val lista = prefs.getStringSet(PREF_HISTORICO, LinkedHashSet())?.toList() ?: return
        if (lista.isEmpty()) return

        val label = TextView(this).apply {
            text = "Recentes:"
            setTextColor(Color.parseColor("#4DD0E1"))
            textSize = 12f
            setPadding(0, 0, 16, 0)
        }
        containerChips.addView(label)

        for (item in lista) {
            val chip = Button(this).apply {
                text = item
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1E293B"))
                setPadding(16, 8, 16, 8)
                setOnClickListener {
                    executarPesquisa(item)
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 12, 0) }
            chip.layoutParams = lp
            containerChips.addView(chip)
        }

        val btnLimpar = Button(this).apply {
            text = "🗑️ Limpar"
            textSize = 10f
            setTextColor(Color.parseColor("#F44336"))
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                getSharedPreferences("historico_prefs", MODE_PRIVATE).edit().remove(PREF_HISTORICO).apply()
                atualizarHistoricoChips()
            }
        }
        containerChips.addView(btnLimpar)
    }

    private fun obterNota(olt: String, acl: String, sr: String, localidade: String): String {
        val chaveUnica = "${olt.trim()}_${acl.trim()}_${sr.trim()}_${localidade.trim()}"
        val prefs = getSharedPreferences("notas_olts", MODE_PRIVATE)
        return prefs.getString(chaveUnica, "") ?: ""
    }

    private fun guardarNota(olt: String, acl: String, sr: String, localidade: String, nota: String) {
        val chaveUnica = "${olt.trim()}_${acl.trim()}_${sr.trim()}_${localidade.trim()}"
        val prefs = getSharedPreferences("notas_olts", MODE_PRIVATE)
        prefs.edit().putString(chaveUnica, nota.trim()).apply()
    }

    private fun partilharFicha(dados: Map<String, String>) {
        val texto = """
            📋 FICHA OLT (OCI VR)
            • OLT: ${dados["OLT"]}
            • ACL: ${dados["ACL"]}
            • SR: ${dados["SR"]}
            • Débito: ${dados["Débito"]}
            • Interface SR: ${dados["Interface SR"]}
            • GECA: ${dados["GECA"]}
            • Localidade: ${dados["Localidade"]}
        """.trimIndent()

        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, texto)
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, "Partilhar ficha OLT com:")
        startActivity(shareIntent)
    }

    private fun criarCard(dados: Map<String, String>): CardView {
        val card = CardView(this).apply {
            radius = 24f
            cardElevation = 12f
            setCardBackgroundColor(Color.parseColor("#C8C8C8"))
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 0, 0, 40)
        card.layoutParams = params

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        val oltNome = dados["OLT"] ?: ""
        val aclNome = dados["ACL"] ?: ""
        val srVal = dados["SR"] ?: ""
        val locVal = dados["Localidade"] ?: ""

        layout.addView(criarTexto("OLT: $oltNome", titulo = true))
        layout.addView(criarTexto("ACL: $aclNome"))
        layout.addView(criarTexto("SR: $srVal"))
        layout.addView(criarTexto("Débito: ${dados["Débito"]}"))
        layout.addView(criarTexto("Interface SR: ${dados["Interface SR"]}"))
        layout.addView(criarTexto("GECA: ${dados["GECA"]}"))
        layout.addView(criarTexto("Localidade: $locVal"))

        // --- NOTAS RÁPIDAS ---
        val notaAtual = obterNota(oltNome, aclNome, srVal, locVal)
        if (notaAtual.isNotEmpty()) {
            val tvNota = TextView(this).apply {
                text = "📝 Nota: $notaAtual"
                setTextColor(Color.parseColor("#006064"))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 16, 0, 8)
            }
            layout.addView(tvNota)
        }

        val mapsLink = (dados["MAPS"] ?: "").trim()
        val l1 = (dados["LAT"] ?: "").trim().replace(",", ".")
        val l2 = (dados["LON"] ?: "").trim().replace(",", ".")
        val nomeExibicao = if (oltNome.isNotEmpty()) oltNome else aclNome

        val btnMapa = Button(this).apply {
            text = "📍 COMO CHEGAR (WAZE / MAPS)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00838F"))
            setPadding(20, 20, 20, 20)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) }
        }

        btnMapa.setOnClickListener {
            if (l1.isNotEmpty() && l2.isNotEmpty() && l1 != "--" && l2 != "--") {
                val geoUri = android.net.Uri.parse("geo:$l1,$l2?q=$l1,$l2")
                val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                val chooser = Intent.createChooser(mapIntent, "Navegar para $nomeExibicao com:")
                startActivity(chooser)
            } else if (mapsLink.isNotEmpty() && mapsLink != "--" && mapsLink.startsWith("http")) {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(mapsLink)))
            } else {
                Toast.makeText(this@PesquisaOLTActivity, "Sem coordenadas GPS disponíveis para esta OLT", Toast.LENGTH_SHORT).show()
            }
        }
        layout.addView(btnMapa)

        // --- BOTÕES LADO A LADO (NOTA E PARTILHAR) ---
        val layoutBotoes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) }
        }

        val btnNota = Button(this).apply {
            text = if (notaAtual.isEmpty()) "✏️ Nota" else "✏️ Nota"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00838F"))
            setPadding(10, 16, 10, 16)
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply { setMargins(0, 0, 6, 0) }
        }
        btnNota.setOnClickListener {
            val input = EditText(this).apply {
                setText(obterNota(oltNome, aclNome, srVal, locVal))
                hint = "Escreve aqui uma nota"
                setPadding(40, 30, 40, 30)
                setTextColor(Color.BLACK)
            }
            AlertDialog.Builder(this)
                .setTitle("Nota de Campo - OLT $oltNome")
                .setView(input)
                .setPositiveButton("Guardar") { _, _ ->
                    val novaNota = input.text.toString().trim()
                    guardarNota(oltNome, aclNome, srVal, locVal, novaNota)
                    Toast.makeText(this, "Nota guardada com sucesso!", Toast.LENGTH_SHORT).show()
                    val et = findViewById<EditText>(R.id.etPesquisa)
                    if (et.text.toString().trim().isNotEmpty()) {
                        executarPesquisa(et.text.toString().trim())
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        val btnPartilhar = Button(this).apply {
            text = "💬 Partilhar"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#25D366"))
            setPadding(10, 16, 10, 16)
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply { setMargins(6, 0, 0, 0) }
        }
        btnPartilhar.setOnClickListener {
            partilharFicha(dados)
        }

        layoutBotoes.addView(btnNota)
        layoutBotoes.addView(btnPartilhar)
        layout.addView(layoutBotoes)

        card.addView(layout)
        return card
    }

    private fun criarTexto(texto: String, titulo: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = texto
        tv.setTextColor(Color.BLACK)
        tv.textSize = if (titulo) 18f else 16f
        if (titulo) {
            tv.setPadding(0, 0, 0, 20)
        }
        return tv
    }

    private fun animarContainer(view: View) {
        view.alpha = 0f
        view.translationY = 40f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(400)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }
}