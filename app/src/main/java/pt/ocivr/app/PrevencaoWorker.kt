package pt.ocivr.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class PrevencaoWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val csvUrl = "https://docs.google.com/spreadsheets/d/1KeKZLjFo_6ufzfV2Baip__Of_0nj1BnjbwHAz1NR4ec/gviz/tq?tqx=out:json&sheet=Semana+Atual"

    override suspend fun doWork(): Result {
        try {
            val (userNet, _) = Credenciais.obter(applicationContext)
            if (userNet.isEmpty()) return Result.success()

            val client = OkHttpClient()
            val request = Request.Builder().url(csvUrl).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return Result.success()

            if (body.trim().startsWith("<!DOCTYPE", ignoreCase = true) || body.trim().startsWith("<html", ignoreCase = true)) {
                return Result.success()
            }

            val linhas = body.lines()
            var nomePrevencao = "--"
            var semanaRaw = "--"

            try {
                val json = body.substring(body.indexOf("{"), body.lastIndexOf("}") + 1)
                val rows = JSONObject(json).getJSONObject("table").getJSONArray("rows")

                val row0 = rows.optJSONObject(0)
                val cells0 = row0?.optJSONArray("c")
                val rawB1 = cells0?.optJSONObject(1)?.optString("v") ?: cells0?.optJSONObject(1)?.opt("v")?.toString() ?: ""
                nomePrevencao = rawB1
                    .replace(Regex("(?i)prevenç[ãa]o[:\\s]*"), "")
                    .trim()
                if (nomePrevencao.isEmpty()) nomePrevencao = "--"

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
            }

            if (nomePrevencao.isNotEmpty()) {
                val userLower = userNet.lowercase().trim()
                val nomeLower = nomePrevencao.lowercase().trim()

                val ehMesmoTecnico = nomeLower.contains(userLower) || userLower.contains(nomeLower)

                if (ehMesmoTecnico) {
                    val prefs = applicationContext.getSharedPreferences("prevencao_worker_cache", Context.MODE_PRIVATE)
                    val ultimaNotificada = prefs.getString("ultima_semana_notificada", "") ?: ""

                    val cal = java.util.Calendar.getInstance()
                    val ehSegundaFeira = cal.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.MONDAY

                    // SÓ NOTIFICA SE A SEMANA FOR NOVA E FOR SEGUNDA-FEIRA (OU PRIMEIRA ATIVAÇÃO DA NOVA SEMANA)
                    if (ultimaNotificada != semanaRaw && (ehSegundaFeira || ultimaNotificada.isEmpty())) {
                        prefs.edit().putString("ultima_semana_notificada", semanaRaw).apply()

                        mostrarNotificacao(
                            "🛡️ OCI VR — Lembrete de Prevenção",
                            "Atenção $nomePrevencao! Esta semana estás de prevenção ($semanaRaw)."
                        )
                    }
                }
            }

        } catch (e: Exception) {
            return Result.retry()
        }
        return Result.success()
    }

    private fun mostrarNotificacao(titulo: String, mensagem: String) {
        val channelId = "prevencao_notifications"
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Lembretes de Prevenção",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, PrevencaoActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(titulo)
            .setContentText(mensagem)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensagem))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1001, notification)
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