package com.zira.assistant

import android.content.Context
import android.net.Uri
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/**
 * Free, public encyclopedia research, with explicit approval, bounded HTTPS requests,
 * no account, private data, paid API, microphone, camera, device control or background UI.
 */
class PublicResearchWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val prefs=applicationContext.getSharedPreferences("zira_local",Context.MODE_PRIVATE)
    private val outcomes=applicationContext.getSharedPreferences("zira_public_research",Context.MODE_PRIVATE)
    private fun proposed(id:String):JSONObject? {
        val entries=runCatching{JSONArray(prefs.getString("proposals","[]")?:"[]")}.getOrNull()?:return null
        for(i in 0 until entries.length()) {
            val p=runCatching{JSONObject(entries.optString(i))}.getOrNull()?:continue
            if(p.optString("id")==id && p.optBoolean("approved") &&
                p.optString("kind") in setOf("RESEARCH","WATCH"))return p
        }
        return null
    }
    override fun doWork():Result {
        val id=inputData.getString("proposal_id")?:return Result.failure()
        val proposal=proposed(id)?:return Result.failure()
        val query=proposal.optString("description").trim()
        if(!eligible(query))return Result.failure()
        if(InteractionGuard.conserve(applicationContext))return Result.retry()
        val data=try {
            val url=Uri.parse("https://en.wikipedia.org/w/api.php").buildUpon()
                .appendQueryParameter("action","query").appendQueryParameter("generator","search")
                .appendQueryParameter("gsrsearch",query).appendQueryParameter("gsrnamespace","0")
                .appendQueryParameter("gsrlimit","3").appendQueryParameter("prop","extracts|info")
                .appendQueryParameter("exintro","1").appendQueryParameter("explaintext","1")
                .appendQueryParameter("exchars","900").appendQueryParameter("exlimit","3")
                .appendQueryParameter("inprop","url").appendQueryParameter("format","json")
                .appendQueryParameter("formatversion","2").build().toString()
            val conn=URL(url).openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects=false;conn.connectTimeout=12_000;conn.readTimeout=18_000
                conn.setRequestProperty("User-Agent","ZiraAndroid/0.5 (public encyclopedia lookup; https://github.com/joshh9409-dev/Zira-android)")
                if(conn.responseCode!=200)error("Public source unavailable")
                val raw=conn.inputStream.bufferedReader().use{reader->
                    val buffer=CharArray(4096);val out=StringBuilder()
                    while(true){val n=reader.read(buffer);if(n<0)break;require(out.length+n<120_000);out.append(buffer,0,n)}
                    out.toString()
                }
                val pages=JSONObject(raw).optJSONObject("query")?.optJSONArray("pages")?:JSONArray()
                val result=JSONArray()
                for(i in 0 until minOf(pages.length(),3)){
                    val page=pages.optJSONObject(i)?:continue
                    val title=page.optString("title").take(200)
                    val extract=page.optString("extract").take(900)
                    val source=page.optString("fullurl")
                    val sourceUri=Uri.parse(source)
                    if(sourceUri.scheme=="https" && sourceUri.host=="en.wikipedia.org" &&
                        !ZiraPolicy.privateContent(title+" "+extract))
                        result.put(JSONObject().put("title",title).put("extract",extract).put("url",source))
                }
                JSONObject().put("checked",Instant.now().toString()).put("items",result).put("status","Public encyclopedia excerpts; not a verified comprehensive investigation.")
            }finally{conn.disconnect()}
        }catch(_:Exception){
            if(proposed(id)!=null && !isStopped)outcomes.edit().putString(id,
                JSONObject().put("checked",Instant.now().toString()).put("status","Public source unavailable; no results verified.").toString()).apply()
            return if(runAttemptCount<2)Result.retry() else Result.failure()
        }
        if(!isStopped && proposed(id)!=null)outcomes.edit().putString(id,data.toString()).apply()
        return Result.success()
    }
    companion object {
        fun eligible(query:String):Boolean = query.length in 3..300 && !ZiraPolicy.privateContent(query) &&
            !Regex("\\b(password|credential|private|account|login|personal address|api key)\\b|[0-9]{7,}",RegexOption.IGNORE_CASE).containsMatchIn(query)
        fun queue(context:Context, id:String, kind:String) {
            val input=workDataOf("proposal_id" to id)
            val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true).build()
            val manager=WorkManager.getInstance(context)
            if(kind=="WATCH")manager.enqueueUniquePeriodicWork("zira-research-$id",ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PublicResearchWorker>(24,TimeUnit.HOURS).setConstraints(constraints).setInputData(input).build())
            else if(kind=="RESEARCH")manager.enqueueUniqueWork("zira-research-$id",ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<PublicResearchWorker>().setConstraints(constraints).setInputData(input).build())
        }
        fun remove(context:Context,id:String) {
            WorkManager.getInstance(context).cancelUniqueWork("zira-research-$id")
            context.getSharedPreferences("zira_public_research",Context.MODE_PRIVATE).edit().remove(id).apply()
        }
    }
}
