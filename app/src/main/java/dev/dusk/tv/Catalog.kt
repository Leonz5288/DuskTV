package dev.dusk.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.Html
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class Art(val id:String,val title:String,val preview:String,val file:String="",val link:String="") {
    fun encode() = JSONObject().put("id",id).put("title",title).put("preview",preview)
        .put("file",file).put("link",link).toString()
    companion object {
        fun parse(s:String):Art = JSONObject(s).run {
            Art(getString("id"),getString("title"),getString("preview"),getString("file"),getString("link"))
        }
    }
}

private val hosts=setOf("wallhaven.cc","th.wallhaven.cc","w.wallhaven.cc","steamcommunity.com","images.steamusercontent.com","steamuserimages-a.akamaihd.net")
private fun fetch(url:String,limit:Int):ByteArray {
    val address=URL(url)
    require(address.protocol=="https" && address.host in hosts)
    val c=address.openConnection() as HttpsURLConnection
    return try {
        c.connectTimeout=8000
        c.readTimeout=16000
        c.instanceFollowRedirects=false
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Android 14; TV) DuskTV/0.2")
        check(c.responseCode==200)
        require(c.contentLengthLong<=limit)
        c.inputStream.use { input ->
            val result=java.io.ByteArrayOutputStream()
            val buf=ByteArray(32768)
            while(true) {
                val n=input.read(buf)
                if(n<0) break
                require(n+result.size()<=limit)
                result.write(buf,0,n)
            }
            result.toByteArray()
        }
    } finally { c.disconnect() }
}
private val keywords=mapOf("风景" to "landscape","海洋" to "ocean","海岸" to "coast","山脉" to "mountains","城市" to "city","夜景" to "night","森林" to "forest","太空" to "space","星空" to "stars","航拍" to "aerial","动漫" to "anime","日落" to "sunset","雪山" to "snowy mountains","海" to "sea")
fun searchArt(term:String,steam:Boolean,page:Int):List<Art> {
    val q=Uri.encode(keywords[term] ?: term)
    if(steam) {
        val html=fetch("https://steamcommunity.com/workshop/browse/?appid=431960&searchtext=$q&p=$page",5000000).decodeToString()
        val items=Regex("""href="https://steamcommunity.com/sharedfiles/filedetails/\?id=(\d+)"[^>]*>\s*<img src="([^"]+)" alt="([^"]*)"""")
        return items.findAll(html).take(24).map {
            val (_,id,thumb,name)=it.groupValues
            Art("steam-$id",Html.fromHtml(name,0).toString(),thumb.replace("&amp;","&"),link="https://steamcommunity.com/sharedfiles/filedetails/?id=$id")
        }.distinctBy { it.id }.toList()
    }
    val src="https://wallhaven.cc/api/v1/search?q=$q&purity=100&atleast=3840x2160&ratios=16x9&sorting=toplist&page=$page"
    val arr=JSONObject(fetch(src,1000000).decodeToString()).getJSONArray("data")
    return (0 until arr.length()).map { arr.getJSONObject(it) }.filter {
        it.getString("purity")=="sfw" && it.getString("id").matches(Regex("[a-zA-Z0-9]+"))
    }.map {
        val id=it.getString("id")
        Art("wh-$id",it.getString("resolution")+"  ·  "+id,it.getJSONObject("thumbs").getString("large"),it.getString("path"),it.getString("url"))
    }
}

private val previews=object:android.util.LruCache<String,Bitmap>(16*1024*1024) {
    override fun sizeOf(key:String,value:Bitmap)=value.byteCount
}
fun Context.thumbnail(art:Art):Bitmap {
    previews.get(art.preview)?.let{return it}
    val data=when {
        art.preview.startsWith("https://") -> fetch(art.preview,4*1024*1024)
        art.preview.startsWith("local-") -> return decodeThumb(File(filesDir,art.preview))
        else -> assets.open(art.preview+".jpg").use { it.readBytes() }
    }
    val info=BitmapFactory.Options().apply {inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(data,0,data.size,info)
    info.inSampleSize=maxOf(1,info.outWidth/600,info.outHeight/400)
    info.inJustDecodeBounds=false
    return checkNotNull(BitmapFactory.decodeByteArray(data,0,data.size,info)).also {previews.put(art.preview,it)}
}
private fun decodeThumb(file:File):Bitmap {
    val opt=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeFile(file.path,opt)
    opt.inSampleSize=maxOf(1,opt.outWidth/600,opt.outHeight/400)
    opt.inJustDecodeBounds=false
    return checkNotNull(BitmapFactory.decodeFile(file.path,opt))
}
fun Context.downloadArt(art:Art):String {
    require(art.id.matches(Regex("wh-[a-zA-Z0-9]+")))
    val id="local-"+art.id
    val out=File(filesDir,id)
    if(!out.exists()) {
        val temp=File.createTempFile("download",null,cacheDir)
        try {
            temp.writeBytes(fetch(art.file,30*1024*1024))
            val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true}
            BitmapFactory.decodeFile(temp.path,bounds)
            check(bounds.outWidth>=3840 && bounds.outHeight>=2160)
            check(temp.renameTo(out))
        } finally { temp.delete() }
    }
    return id
}
fun code(url:String):Bitmap {
    val grid=QRCodeWriter().encode(url,BarcodeFormat.QR_CODE,480,480)
    return Bitmap.createBitmap(IntArray(480*480){if(grid[it%480,it/480]) -16777216 else -1},480,480,Bitmap.Config.ARGB_8888)
}
