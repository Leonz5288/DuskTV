package dev.dusk.tv

import android.content.Context
import android.provider.Settings
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

private const val quick = "127.0.0.1:10913"
private fun Context.currentProxy() = Settings.Global.getString(contentResolver,"http_proxy").orEmpty()

fun Context.proxyLabel():String {
    val state=currentProxy()
    if(state in listOf("",":0","null")) return "代理 · 关"
    if(state!=quick) return "其他代理"
    val alive=runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1",10913),800)
            s.soTimeout=1500
            s.getOutputStream().write("CONNECT www.gstatic.com:443 HTTP/1.1\r\nHost: www.gstatic.com:443\r\n\r\n".toByteArray())
            s.getInputStream().bufferedReader().readLine()?.contains(" 200 ")==true
        }
    }.getOrDefault(false)
    return if(alive) "代理 · 通" else "代理 · 异常"
}
fun Context.toggleProxy():String {
    val file=File(filesDir,"dusk-mac")
    if(!file.exists() || System.currentTimeMillis()-file.lastModified() !in 0..12000)
        return "Mac 助手不可达，请检查 ADB"
    val action=when(currentProxy()) {
        quick -> "off"
        "",":0","null" -> "on"
        else -> return "已有其他代理，未修改"
    }
    if(action=="on" && file.readText().trim()!="ready") return "请先在 Mac 打开 QuickQ"
    val temp=File(filesDir,"proxy-tmp")
    temp.writeText("$action ${System.currentTimeMillis()/1000}")
    check(temp.renameTo(File(filesDir,"dusk-request")))
    return if(action=="on") "正在开启 QuickQ 代理" else "正在切换直连"
}
