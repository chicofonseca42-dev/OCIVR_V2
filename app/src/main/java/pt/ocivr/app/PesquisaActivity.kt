package pt.ocivr.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import okhttp3.*
import java.io.IOException

class PesquisaActivity : AppCompatActivity() {

    private val sheetUrl =
        "https://docs.google.com/spreadsheets/d/e/2PACX-1vSW12c1Df2sJq9F1vyWfBlnbVzcYhLBuzIG9CruJiTjwCxWaHO8UOYj11KX3hnGRn-yejD-r5dbe_X2/pub?gid=0&single=true&output=csv"

    private val nomeFicheiroCache = "base_cache.csv"
    private val prefHistorico = "historico_circuitos"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pesquisa)

        val btnPesquisar = findViewById<View>(R.id.btnPesquisar)
        val etNumero = findViewById<EditText>(R.id.etNumero)

        atualizarHistoricoChips()

        etNumero.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                executarPesquisa(etNumero.text.toString().trim())
                true
            } else false
        }

        btnPesquisar.setOnClickListener {
            executarPesquisa(etNumero.text.toString().trim())
        }
    }

    private fun executarPesquisa(numero: String) {
        val etNumero = findViewById<EditText>(R.id.etNumero)
        etNumero.setText(numero)
        etNumero.setSelection(numero.length)

        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etNumero.windowToken, 0)

        if (numero.isEmpty()) {
            Toast.makeText(this, "Introduz um número", Toast.LENGTH_SHORT).show()
            return
        }

        guardarHistorico(numero)
        val container = findViewById<LinearLayout>(R.id.containerResultados)
        container.removeAllViews()

        buscarResultadosAgrupados(numero) { resultados ->
            runOnUiThread {
                if (resultados.isEmpty()) {
                    Toast.makeText(this, "Número não encontrado", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                for (item in resultados) {
                    container.addView(criarCard(item))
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

    private fun buscarResultadosAgrupados(
        numero: String,
        callback: (List<Map<String, Any>>) -> Unit
    ) {
        val cacheLocal = lerCache()

        if (cacheLocal != null) {
            processarCSV(cacheLocal, numero, callback)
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
                        processarCSV(body, numero, callback)
                    } else {
                        callback(emptyList())
                    }
                }
            })
    }

    private fun processarCSV(
        body: String,
        numero: String,
        callback: (List<Map<String, Any>>) -> Unit
    ) {
        val redeParaBlocos = mutableMapOf<String, MutableMap<String, MutableList<String>>>()
        val ordemRedes = mutableListOf<String>()
        var numeroCircuito = numero

        for (linha in body.split("\n").drop(1)) {
            val colunas = linha.split(",")
            if (colunas.size >= 7 &&
                colunas[0].trim().equals(numero.trim(), ignoreCase = true)
            ) {
                numeroCircuito = colunas[0].trim()
                val mfr = colunas[3].trim()
                val sb = colunas[4].replace("SB", "", true).trim()
                val odf = colunas[5].trim()
                val posicao = colunas[2].trim()
                val rede = colunas[6].trim()

                val blocoChave = "ODF: $odf | SB: $sb | MFR: $mfr"

                if (!ordemRedes.contains(rede)) {
                    ordemRedes.add(rede)
                }
                if (!redeParaBlocos.containsKey(rede)) {
                    redeParaBlocos[rede] = mutableMapOf()
                }
                if (!redeParaBlocos[rede]!!.containsKey(blocoChave)) {
                    redeParaBlocos[rede]!![blocoChave] = mutableListOf()
                }
                redeParaBlocos[rede]!![blocoChave]?.add(posicao)
            }
        }

        val resultadoFinal = mutableListOf<Map<String, Any>>()

        for (rede in ordemRedes) {
            val blocosMap = redeParaBlocos[rede]!!

            val listaItensBloco = mutableListOf<Map<String, String>>()
            for (blocoChave in blocosMap.keys) {
                val posicoesList = blocosMap[blocoChave]!!.sortedBy { it.toIntOrNull() ?: 0 }
                val posicoesStr = posicoesList.joinToString(" e ")

                val partes = blocoChave.split(" | ")
                val odfVal = partes.getOrNull(0)?.substringAfter("ODF: ")?.trim() ?: ""
                val sbVal = partes.getOrNull(1)?.substringAfter("SB: ")?.trim() ?: ""
                val mfrVal = partes.getOrNull(2)?.substringAfter("MFR: ")?.trim() ?: ""

                listaItensBloco.add(
                    mapOf(
                        "odf" to odfVal,
                        "sb" to sbVal,
                        "mfr" to mfrVal,
                        "posicao" to posicoesStr
                    )
                )
            }

            resultadoFinal.add(
                mapOf(
                    "numero" to numeroCircuito,
                    "rede" to rede,
                    "blocos" to listaItensBloco
                )
            )
        }

        callback(resultadoFinal)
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
        val prefs = getSharedPreferences("notas_circuitos", MODE_PRIVATE)
        return prefs.getString(chave.trim(), "") ?: ""
    }

    private fun guardarNota(chave: String, nota: String) {
        val prefs = getSharedPreferences("notas_circuitos", MODE_PRIVATE)
        prefs.edit().putString(chave.trim(), nota.trim()).apply()
    }

    private fun criarCard(item: Map<String, Any>): CardView {
        val numero = item["numero"] as? String ?: ""
        val rede = item["rede"] as? String ?: ""
        @Suppress("UNCHECKED_CAST")
        val blocos = item["blocos"] as? List<Map<String, String>> ?: emptyList()

        val card = CardView(this).apply {
            radius = 24f
            cardElevation = 12f
            setCardBackgroundColor(Color.parseColor("#C8C8C8"))
        }
        animarCard(card)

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

        layout.addView(criarTexto("Número: $numero", true))
        val tvRede = criarTexto("Rede: $rede", true)
        tvRede.setTextColor(Color.parseColor("#006064"))
        layout.addView(tvRede)

        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                2
            ).apply { setMargins(0, 4, 0, 16) }
            setBackgroundColor(Color.parseColor("#44000000"))
        }
        layout.addView(divider)

        for (bloco in blocos) {
            val odf = bloco["odf"] ?: ""
            val sb = bloco["sb"] ?: ""
            val mfr = bloco["mfr"] ?: ""
            val pos = bloco["posicao"] ?: ""

            val tvBloco = criarTexto("ODF: $odf | SB: $sb | MFR: $mfr | Fibras: $pos", false)
            tvBloco.textSize = 13.5f
            layout.addView(tvBloco)
            
            val spacer = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    8
                )
            }
            layout.addView(spacer)
        }

        val chaveNota = "${numero}_${rede}"
        val notaAtual = obterNota(chaveNota)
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

        val btnNota = Button(this).apply {
            text = if (notaAtual.isEmpty()) "✏️ Adicionar Nota" else "✏️ Editar Nota"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00838F"))
            setPadding(20, 20, 20, 20)
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) }
        }
        btnNota.setOnClickListener {
            val input = EditText(this).apply {
                setText(obterNota(chaveNota))
                hint = "Escreve aqui uma nota (ex: Chave mudada)"
                setPadding(40, 30, 40, 30)
                setTextColor(Color.BLACK)
            }
            AlertDialog.Builder(this)
                .setTitle("Nota - Circuito $numero (Rede $rede)")
                .setView(input)
                .setPositiveButton("Guardar") { _, _ ->
                    val novaNota = input.text.toString().trim()
                    guardarNota(chaveNota, novaNota)
                    Toast.makeText(this, "Nota guardada com sucesso!", Toast.LENGTH_SHORT).show()
                    val et = findViewById<EditText>(R.id.etNumero)
                    if (et.text.toString().trim().isNotEmpty()) {
                        executarPesquisa(et.text.toString().trim())
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        layout.addView(btnNota)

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

    private fun animarCard(card: CardView) {
        card.alpha = 0f
        card.translationY = 80f
        card.post {
            card.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(400)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
    }
}