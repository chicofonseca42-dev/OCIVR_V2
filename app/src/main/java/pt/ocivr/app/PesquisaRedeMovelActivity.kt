package pt.ocivr.app

import androidx.core.net.toUri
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
import okhttp3.*
import java.io.IOException

class PesquisaRedeMovelActivity : AppCompatActivity() {

    private val sheetUrl =
        "https://docs.google.com/spreadsheets/d/e/2PACX-1vTOTDRMPpRIaj-TZCXRtO_2bZhnqdFxyua9ZvKdlG5tZ12PYHKxXfWcxKItuM4HUxJMl4mqjRaol7i_/pub?gid=1608582643&single=true&output=csv"

    private val nomeFicheiroCache = "rede_movel_cache.csv"
    private val prefHistorico = "historico_rede_movel"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pesquisa_rede_movel)

        val btnPesquisar = findViewById<View>(R.id.btnPesquisar)
        val etPesquisa = findViewById<EditText>(R.id.etPesquisa)

        atualizarHistoricoChips()

        etPesquisa.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE) {
                executarPesquisa(etPesquisa.text.toString().trim())
                true
            } else false
        }

        btnPesquisar.setOnClickListener {
            executarPesquisa(etPesquisa.text.toString().trim())
        }
    }

    private fun executarPesquisa(termo: String) {
        val et = findViewById<EditText>(R.id.etPesquisa)
        et.setText(termo)
        et.setSelection(termo.length)

        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(et.windowToken, 0)

        if (termo.isEmpty()) {
            Toast.makeText(this, getString(R.string.introduz_id), Toast.LENGTH_SHORT).show()
            return
        }

        guardarHistorico(termo)
        val container = findViewById<LinearLayout>(R.id.containerResultados)
        container.removeAllViews()

        buscarRedeMovel(termo) { resultados ->
            runOnUiThread {
                if (resultados.isEmpty()) {
                    Toast.makeText(this, getString(R.string.site_nao_encontrado), Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                for (resultado in resultados) {
                    container.addView(
                        criarCard(
                            resultado["ID"] ?: "",
                            resultado["NOME"] ?: "",
                            resultado["LAT"] ?: "",
                            resultado["LON"] ?: "",
                            resultado["MAPS"] ?: "",
                            resultado["CONCELHO"] ?: ""
                        )
                    )
                }
            }
        }
    }

    private fun guardarHistorico(termo: String) {
        if (termo.isBlank()) return
        val prefs = getSharedPreferences("historico_prefs", MODE_PRIVATE)
        val setAtual = prefs.getStringSet(prefHistorico, LinkedHashSet()) ?: LinkedHashSet()
        val novoSet = LinkedHashSet<String>()
        novoSet.add(termo)
        novoSet.addAll(setAtual.take(4))
        prefs.edit().putStringSet(prefHistorico, novoSet).apply()
    }

    private fun atualizarHistoricoChips() {
        val containerChips = findViewById<LinearLayout>(R.id.containerHistorico) ?: return
        containerChips.removeAllViews()

        val prefs = getSharedPreferences("historico_prefs", MODE_PRIVATE)
        val lista = prefs.getStringSet(prefHistorico, LinkedHashSet())?.toList() ?: return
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
                getSharedPreferences("historico_prefs", MODE_PRIVATE).edit().remove(prefHistorico).apply()
                atualizarHistoricoChips()
            }
        }
        containerChips.addView(btnLimpar)
    }

    private fun buscarRedeMovel(
        termo: String,
        callback: (List<Map<String, String>>) -> Unit
    ) {
        val cacheLocal = lerCache()
        if (cacheLocal != null) {
            processarCSV(cacheLocal, termo, callback)
            return
        }

        val client = OkHttpClient()
        client.newCall(Request.Builder().url(sheetUrl).build())
            .enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    callback(emptyList())
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = response.body?.string()
                    if (body != null) {
                        guardarCache(body)
                        processarCSV(body, termo, callback)
                    } else {
                        callback(emptyList())
                    }
                }
            })
    }

    private fun processarCSV(
        body: String,
        termo: String,
        callback: (List<Map<String, String>>) -> Unit
    ) {
        val termoLower = termo.trim().lowercase()
        val resultados = mutableListOf<Map<String, String>>()

        for (linha in body.split("\n").drop(1)) {
            val limpa = linha.split(
                Regex(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
            ).map { it.replace("\"", "").trim() }

            if (limpa.size >= 5) {
                val id = limpa[0]
                val nome = limpa[1]
                val lat = limpa[2]
                val lon = limpa[3]
                val maps = limpa[4]
                val concelho = if (limpa.size >= 6) limpa[5] else ""

                if (id.equals(termoLower, ignoreCase = true) ||
                    concelho.equals(termoLower, ignoreCase = true)
                ) {
                    resultados.add(
                        mapOf(
                            "ID" to id,
                            "NOME" to nome,
                            "LAT" to lat,
                            "LON" to lon,
                            "MAPS" to maps,
                            "CONCELHO" to concelho
                        )
                    )
                }
            }
        }
        callback(resultados)
    }

    private fun guardarCache(conteudo: String) {
        openFileOutput(nomeFicheiroCache, MODE_PRIVATE)
            .use { it.write(conteudo.toByteArray()) }
    }

    private fun lerCache(): String? =
        try {
            openFileInput(nomeFicheiroCache)
                .bufferedReader()
                .use { it.readText() }
        } catch (_: Exception) {
            null
        }

    private fun obterNota(chave: String): String {
        val prefs = getSharedPreferences("notas_rede_movel", MODE_PRIVATE)
        return prefs.getString(chave.trim(), "") ?: ""
    }

    private fun guardarNota(chave: String, nota: String) {
        val prefs = getSharedPreferences("notas_rede_movel", MODE_PRIVATE)
        prefs.edit().putString(chave.trim(), nota.trim()).apply()
    }

    private fun partilharFicha(id: String, nome: String, concelho: String, lat: String, lon: String, mapsLink: String) {
        val texto = """
            📋 FICHA REDE MÓVEL (OCI VR)
            • ID: $id
            • Nome: $nome
            • Concelho: $concelho
            • Latitude: $lat
            • Longitude: $lon
            • Maps: $mapsLink
        """.trimIndent()

        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, texto)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, "Partilhar site com:"))
    }

    private fun criarCard(
        id: String,
        nome: String,
        lat: String,
        lon: String,
        mapsLink: String,
        concelho: String
    ): CardView {

        val card = CardView(this).apply {
            radius = 24f
            cardElevation = 12f
            setCardBackgroundColor(Color.WHITE)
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

        layout.addView(criarTexto("ID: $id", true))
        layout.addView(criarTexto("Nome: $nome"))
        if (concelho.isNotEmpty()) {
            layout.addView(criarTexto("Concelho: $concelho"))
        }
        layout.addView(criarTexto("Latitude: $lat"))
        layout.addView(criarTexto("Longitude: $lon"))

        // --- NOTAS RÁPIDAS ---
        val notaAtual = obterNota(id)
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
            val l1 = lat.trim().replace(",", ".")
            val l2 = lon.trim().replace(",", ".")
            if (l1.isNotEmpty() && l2.isNotEmpty() && l1 != "--" && l2 != "--") {
                val geoUri = android.net.Uri.parse("geo:$l1,$l2?q=$l1,$l2")
                val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                val chooser = Intent.createChooser(mapIntent, "Navegar para $nome com:")
                startActivity(chooser)
            } else if (mapsLink.isNotEmpty() && mapsLink != "--") {
                startActivity(Intent(Intent.ACTION_VIEW, mapsLink.toUri()))
            } else {
                Toast.makeText(this@PesquisaRedeMovelActivity, "Sem coordenadas GPS disponíveis", Toast.LENGTH_SHORT).show()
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
            text = "✏️ Nota"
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
                setText(obterNota(id))
                hint = "Escreve aqui uma nota"
                setPadding(40, 30, 40, 30)
                setTextColor(Color.BLACK)
            }
            AlertDialog.Builder(this)
                .setTitle("Nota de Campo - Site $id")
                .setView(input)
                .setPositiveButton("Guardar") { _, _ ->
                    val novaNota = input.text.toString().trim()
                    guardarNota(id, novaNota)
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
            partilharFicha(id, nome, concelho, lat, lon, mapsLink)
        }

        layoutBotoes.addView(btnNota)
        layoutBotoes.addView(btnPartilhar)
        layout.addView(layoutBotoes)

        card.addView(layout)
        return card
    }

    private fun criarTexto(
        texto: String,
        titulo: Boolean = false
    ): TextView {
        val tv = TextView(this)
        tv.text = texto
        tv.setTextColor(Color.BLACK)
        tv.textSize = if (titulo) 18f else 16f
        if (titulo) {
            tv.setPadding(0, 0, 0, 20)
        }
        return tv
    }
}