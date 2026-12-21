package pt.ocivr.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

class PrevencaoActivity : AppCompatActivity() {

    private val csvUrl = "https://docs.google.com/spreadsheets/d/1KeKZLjFo_6ufzfV2Baip__Of_0nj1BnjbwHAz1NR4ec/gviz/tq?tqx=out:json&sheet=Semana+Atual"
    private val urlSheet = "https://docs.google.com/spreadsheets/d/1KeKZLjFo_6ufzfV2Baip__Of_0nj1BnjbwHAz1NR4ec/edit?usp=sharing"
    private val PREFS = "prevencao_cache"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_prevencao)

        // ── Mostrar cache imediatamente ──
        mostrarCache()

        // ── Atualizar em background ──
        carregarDados()

        findViewById<View>(R.id.btnVerSheet).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(urlSheet)))
        }

        findViewById<View>(R.id.btnAtualizar).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            carregarDados()
        }
    }

    // ─────────────────────────────────────────
    // Mostra os dados guardados em cache
    // ─────────────────────────────────────────
    private fun mostrarCache() {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val nome   = prefs.getString("nome", null)
        val semana = prefs.getString("semana", null)

        if (nome != null && semana != null) {
            findViewById<TextView>(R.id.txtNomePrevencao).text = nome
            findViewById<TextView>(R.id.txtSemana).text = semana
            findViewById<TextView>(R.id.txtEstado).text = "✓ Prevenção encontrada"
        } else {
            findViewById<TextView>(R.id.txtEstado).text = "A carregar..."
        }
    }

    // ─────────────────────────────────────────
    // Guarda os dados em cache
    // ─────────────────────────────────────────
    private fun guardarCache(nome: String, semana: String) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("nome", nome)
            putString("semana", semana)
        }
    }

    // ─────────────────────────────────────────
    // Carrega dados da Google Sheet
    // ─────────────────────────────────────────
    private fun carregarDados() {
        val txtNome   = findViewById<TextView>(R.id.txtNomePrevencao)
        val txtSemana = findViewById<TextView>(R.id.txtSemana)
        val txtEstado = findViewById<TextView>(R.id.txtEstado)

        txtEstado.text = "A atualizar..."

        val client = OkHttpClient()
        val request = Request.Builder().url(csvUrl).build()

        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                runOnUiThread {
                    // Se falhar mantém a cache e avisa
                    txtEstado.text = "⚠️ Sem ligação — a mostrar dados guardados"
                }
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                val body = response.body?.string() ?: return

                if (body.trim().startsWith("<!DOCTYPE", ignoreCase = true) || body.trim().startsWith("<html", ignoreCase = true)) {
                    runOnUiThread {
                        txtEstado.text = "⚠️ A folha necessita de acesso público"
                    }
                    return
                }

                var nomePrevencao = "--"
                var semanaRaw = "--"

                try {
                    val json = body.substring(body.indexOf("{"), body.lastIndexOf("}") + 1)
                    val rows = JSONObject(json).getJSONObject("table").getJSONArray("rows")
                    android.util.Log.d("PREVENCAO_JSON", rows.toString())

                    // 1. Técnico de Prevenção da célula B1 (Row 0, Col 1)
                    val row0 = rows.optJSONObject(0)
                    val cells0 = row0?.optJSONArray("c")
                    val rawB1 = cells0?.optJSONObject(1)?.optString("v") ?: cells0?.optJSONObject(1)?.opt("v")?.toString() ?: ""
                    nomePrevencao = rawB1
                        .replace(Regex("(?i)prevenç[ãa]o[:\\s]*"), "")
                        .trim()
                    if (nomePrevencao.isEmpty()) nomePrevencao = "--"

                    // 2. Semana e Data (procurar "Semana:")
                    for (i in 0 until rows.length()) {
                        val cells = rows.getJSONObject(i).optJSONArray("c") ?: continue
                        for (j in 0 until cells.length()) {
                            val cellObj = cells.optJSONObject(j)
                            val v = cellObj?.optString("v") ?: cellObj?.opt("v")?.toString() ?: ""
                            if (v.startsWith("Semana:", ignoreCase = true)) {
                                semanaRaw = v
                                break
                            }
                        }
                        if (semanaRaw != "--") break
                    }
                } catch (e: Exception) {
                    android.util.Log.e("PREVENCAO", "Erro ao fazer parse do JSON: ${e.message}")
                }
                android.util.Log.d("PREVENCAO_DEBUG", "nomePrevencao: $nomePrevencao | semanaRaw: $semanaRaw")

                val semanaFormatada = formatarSemana(semanaRaw)

                // Guardar em cache
                guardarCache(nomePrevencao, semanaFormatada)

                runOnUiThread {
                    txtSemana.text = semanaFormatada
                    txtNome.text   = nomePrevencao
                    txtEstado.text = if (nomePrevencao != "--") "✓ Prevenção encontrada" else "Sem prevenção definida"
                }
            }
        })
    }

    private fun formatarSemana(raw: String): String {
        return try {
            val partes = raw.removePrefix("Semana:").trim()
            val idx = partes.indexOf(" de ")
            if (idx < 0) return raw
            val numSemana = partes.substring(0, idx).trim()
            val datas = partes.substring(idx + 4).trim()
            val dataPartes = datas.split(" a ")
            val inicio = formatarData(dataPartes.getOrNull(0)?.trim() ?: "")
            val fim    = formatarData(dataPartes.getOrNull(1)?.trim() ?: "")
            "Semana $numSemana\n$inicio  →  $fim"
        } catch (e: Exception) {
            raw
        }
    }

    private fun formatarData(data: String): String {
        return try {
            val partes = data.split("/")
            val dia = partes[0].padStart(2, '0')
            val mes = when (partes[1].trim()) {
                "1",  "01" -> "Jan"
                "2",  "02" -> "Fev"
                "3",  "03" -> "Mar"
                "4",  "04" -> "Abr"
                "5",  "05" -> "Mai"
                "6",  "06" -> "Jun"
                "7",  "07" -> "Jul"
                "8",  "08" -> "Ago"
                "9",  "09" -> "Set"
                "10"       -> "Out"
                "11"       -> "Nov"
                "12"       -> "Dez"
                else -> partes[1]
            }
            "$dia $mes"
        } catch (e: Exception) {
            data
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { result.add(current.toString()); current = StringBuilder() }
                else -> current.append(ch)
            }
        }
        result.add(current.toString())
        return result
    }
}