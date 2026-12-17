@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.dusk.tv

import android.content.*
import android.net.*
import android.os.*
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val white = Color.White
private val sheet = Color(0xee0c202d)
private const val ps = "ps5"
private val defaults = listOf(ps,spotify,ifvod)
private val builtins = mapOf(ps to R.drawable.ps, spotify to R.drawable.spotify, ifvod to R.drawable.sail,
    "proxy" to R.drawable.shield,"gallery" to R.drawable.gallery,"apps" to R.drawable.apps,"settings" to R.drawable.settings)
private val labels = mapOf(ps to "PS5 · HDMI 4", spotify to "Spotify", ifvod to "爱壹帆",
    "gallery" to "壁纸图库","apps" to "全部应用","settings" to "设置")
private val scenes = mapOf("coast" to "纳帕利海岸 · 夏威夷","sun" to "海岸晨光 · 夏威夷")
private fun String?.parts() = this?.split('|')?.filter { it.isNotEmpty() }.orEmpty()

class MainActivity : ComponentActivity() {
    private var playing by mutableStateOf(false)
    private var asHome by mutableStateOf(false)
    private var proxyText by mutableStateOf("代理 · …")
    private var entries by mutableStateOf<List<Entry>>(emptyList())
    private var page by mutableStateOf("")
    private var selected by mutableStateOf("")
    private var idle by mutableStateOf(false)
    private var wakeKey = -1
    private val timer = Handler(Looper.getMainLooper())
    private val dim = Runnable { if (page.isEmpty() && hasWindowFocus()) idle = true }
    private fun touch() {
        timer.removeCallbacks(dim)
        idle = false
        timer.postDelayed(dim,30000)
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (idle && event.action == KeyEvent.ACTION_DOWN) wakeKey = event.keyCode
        touch()
        if (event.keyCode == wakeKey) {
            if (event.action == KeyEvent.ACTION_UP) wakeKey = -1
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_HOVER_MOVE || ev.actionMasked == MotionEvent.ACTION_SCROLL) touch()
        return super.dispatchGenericMotionEvent(ev)
    }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (idle) { touch(); return true }
        touch()
        return super.dispatchTouchEvent(ev)
    }
    override fun onResume() {
        super.onResume()
        playing=true
        asHome=getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
        touch()
        lifecycleScope.launch { entries = withContext(Dispatchers.IO) { scan() } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if(intent.hasCategory(Intent.CATEGORY_HOME)) { page=""; touch() }
    }
    private fun stock() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClassName("com.jamdeo.tv.vod","com.ju.main.launcher.LauncherActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun onPause() { playing=false; timer.removeCallbacks(dim); super.onPause() }
    private fun message(text: String) = Toast.makeText(this,text,Toast.LENGTH_SHORT).show()
    private fun change(block: (MutablePreferences) -> Unit) {
        lifecycleScope.launch { store.edit { block(it) } }
    }
    private var iconFor: String? = null
    private val videoPick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) lifecycleScope.launch {
            message("正在导入视频…")
            val id=withContext(Dispatchers.IO){runCatching { importFilm(uri) }.getOrNull()}
            if(id==null) message("无法导入，请选择 1 GB 以下的兼容视频")
            else { change { it[wallKey]=id };page="" }
        }
    }
    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val forApp = iconFor
        iconFor = null
        if (uri != null) lifecycleScope.launch {
            val id = "local-${System.currentTimeMillis()}"
            val target = File(filesDir,id)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)!!.use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                    decodeWall(id)
                }.isSuccess
            }
            if (ok && forApp != null) {
                val icon = File(filesDir,"icon-$id")
                if (target.renameTo(icon)) {
                    change { it[stringPreferencesKey("icon-$forApp")] = icon.name }
                    page = ""
                } else message("无法保存图标")
            } else if (ok) { change { it[wallKey] = id }; page = "" }
            else { target.delete(); message("无法读取这张图片") }
        }
    }
    private fun launch(id: String) {
        runCatching {
            when (id) {
                "gallery","apps","settings" -> page = id
                "proxy" -> lifecycleScope.launch {
                    message(withContext(Dispatchers.IO) { runCatching {toggleProxy()}.getOrDefault("请求未发送") })
                    delay(3100)
                    proxyText=withContext(Dispatchers.IO) { proxyLabel() }
                }
                "system" -> startActivity(Intent(Settings.ACTION_SETTINGS))
                "access" -> startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                "engine" -> {
                    val pkg="io.wallpaperengine.weclient"
                    val intent=packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: packageManager.getLaunchIntentForPackage(pkg)
                    if(intent!=null) startActivity(intent) else message("电视未安装 Wallpaper Engine，请扫码在 Steam 查看")
                }
                "video" -> videoPick.launch("video/*")
                "import" -> pick.launch("image/*")
                ps -> {
                    // This service requests the vendor picker. Never inject input or factory keys.
                    checkNotNull(startService(Intent("com.hisense.tv.start_inputs")
                        .setClassName("com.hisense.tv.inputs","com.hisense.tv.InputsUIService")))
                    message("请在信号源中选择 HDMI 4")
                }
                else -> startActivity(entries.first { it.pkg == id }.intent)
            }
        }.onFailure { message(if (id==ps) "请用遥控器信号源键选择 HDMI 4" else "此入口暂不可用") }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { CompositionLocalProvider(LocalContentColor provides white) { Desktop() } } }
    }
    @Composable private fun Desktop() {
        val prefs by store.data.collectAsState(initial = emptyPreferences())
        val wallId = prefs[wallKey] ?: "coast"
        val bg by produceState<Wall?>(null,wallId) {
            value = withContext(Dispatchers.IO) { runCatching { decodeWall(wallId) }.getOrElse { decodeWall("coast") } }
        }
        val overrides = prefs.asMap().filterKeys { it.name.startsWith("icon-") }.mapKeys { it.key.name.removePrefix("icon-") }
        val customIcons by produceState<Map<String,android.graphics.Bitmap>>(emptyMap(),overrides) {
            value = withContext(Dispatchers.IO) {
                overrides.mapNotNull { (id,name) ->
                    runCatching {
                        val src = android.graphics.ImageDecoder.createSource(File(filesDir,name.toString()))
                        id to android.graphics.ImageDecoder.decodeBitmap(src) { decoder,info,_ ->
                            val scale = 128f / maxOf(info.size.width,info.size.height)
                            decoder.setTargetSize((scale*info.size.width).toInt().coerceAtLeast(1),
                                (scale*info.size.height).toInt().coerceAtLeast(1))
                        }
                    }.getOrNull()
                }.toMap()
            }
        }
        val favorites = prefs[favKey]?.parts() ?: defaults
        val hidden = prefs[hiddenKey].parts()
        val dock = favorites + listOf("gallery","apps","proxy","settings")
        val track by MusicAccess.track.collectAsState()
        var whenNow by remember { mutableStateOf(LocalDateTime.now()) }
        var connected by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            while (true) {
                whenNow = LocalDateTime.now()
                connected = getSystemService(ConnectivityManager::class.java).activeNetwork != null
                delay(5000)
            }
        }
        LaunchedEffect(playing) {
            while(playing) {
                proxyText=withContext(Dispatchers.IO) { proxyLabel() }
                delay(20000)
            }
        }
        BackHandler(asHome && page.isEmpty()) { touch() }
        BackHandler(page.isNotEmpty()) { page = ""; touch() }
        val alpha by animateFloatAsState(if (idle) 0f else 1f,tween(600))
        val focus = remember { FocusRequester() }
        var last by remember { mutableStateOf(ps) }
        Box(Modifier.fillMaxSize().background(sheet)) {
            bg?.let { Image(it.image.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds) }
            val film=wallId.endsWith(".mp4.jpg")
            if (film && playing && page.isEmpty()) Film(File(filesDir,wallId.removeSuffix(".jpg")).path)
            Box(Modifier.fillMaxSize().alpha(.45f+.55f*alpha).background(Brush.verticalGradient(
                0f to Color(0x66071725), .4f to Color.Transparent,.58f to Color.Transparent,1f to Color(0x9905141c))))
            if (page.isEmpty()) Column(Modifier.offset(53.dp,40.dp)) {
                Clock(whenNow.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)))
                Text(whenNow.format(DateTimeFormatter.ofPattern("M 月 d 日　EEEE",Locale.CHINA)),
                    Modifier.alpha(alpha).padding(start=3.dp),fontSize=15.sp,color=white)
            }
            if (page.isEmpty()) track?.let { Song(it,Modifier.align(Alignment.TopEnd).padding(52.dp)) }
            if (page.isEmpty()) {
                LaunchedEffect(page,dock) { focus.requestFocus() }
                Box(Modifier.fillMaxSize().alpha(alpha)) {
                    Row(Modifier.offset(116.dp,363.dp).width(728.dp),verticalAlignment=Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.pin),null,Modifier.size(15.dp))
                        Text(scenes[wallId] ?: "我的壁纸",Modifier.padding(start=5.dp).weight(1f),fontSize=12.sp,color=white)
                        if (connected) Image(painterResource(R.drawable.wifi),"网络已连接",Modifier.size(18.dp))
                    }
                    Row(Modifier.align(Alignment.TopCenter).padding(top=407.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        val first = remember(dock) { last.takeIf { it in dock } ?: dock.first() }
                        dock.forEach { id ->
                            key(id) { Tile(id,if(id=="proxy") proxyText else prefs[stringPreferencesKey("name-$id")],customIcons[id],entries.find { it.pkg==id },if(film)null else bg, if(id==first) Modifier.focusRequester(focus) else Modifier,
                                { last=id },{launch(id)},if(id in favorites) ({ selected=id; page="edit" }) else null) }
                        }
                    }
                }
            } else {
                if(page=="gallery") Gallery(prefs,{ id -> change { it[wallKey]=id };page="" },::launch,{page=""})
                else Panel(prefs,favorites,hidden,customIcons)
            }
        }
    }
    @Composable private fun Panel(prefs: Preferences,favorites: List<String>,hidden: List<String>,customIcons:Map<String,android.graphics.Bitmap>) {
        val request = remember(page) { FocusRequester() }

        val title = when(page) {
            "gallery" -> "壁纸图库"
            "apps" -> "全部应用"
            "hidden" -> "已隐藏"
            "edit" -> labels[selected] ?: entries.find { it.pkg==selected }?.label.orEmpty()
            else -> "设置"
        }
        val actions = linkedMapOf<String,()->Unit>()
        fun save(list: List<String>) {
            change { it[favKey]=list.joinToString("|") }
            page=""
        }
        when(page) {

            "apps" -> actions["已隐藏 (${hidden.size})"] = { page="hidden" }
            "settings" -> {
                actions["电视设置"] = { launch("system") }
                actions["Spotify · 通知使用权"] = { launch("access") }
                actions["恢复默认收藏"] = { change { it[favKey]=defaults.joinToString("|");it.remove(hiddenKey) };page="" }
                actions[if(asHome) "打开 JUOS" else "退出暮色"] = { if(asHome) stock() else finish() }
            }
            "edit" -> {
                actions["更换图标"] = { iconFor=selected;launch("import") }
                val index = favorites.indexOf(selected)
                if (index>=0) {
                    if(index>0) actions["向左移动"] = {save(favorites.toMutableList().apply {add(index-1,removeAt(index))})}
                    if(index<favorites.lastIndex) actions["向右移动"] = {save(favorites.toMutableList().apply {add(index+1,removeAt(index))})}
                    actions["取消收藏"] = { save(favorites-selected) }
                } else actions["收藏到首页"] = {
                    if (favorites.size<3) save(favorites+selected) else message("请先取消一个收藏，首页可放三个常用入口")
                }
                if(selected!=ps) actions["隐藏"] = {
                    change { it[hiddenKey]=(hidden+selected).joinToString("|");it[favKey]=(favorites-selected).joinToString("|") }
                    page=""
                }
            }
        }
        actions["返回主页"] = {page=""}
        Column(Modifier.fillMaxSize().background(sheet).padding(44.dp,32.dp)) {
            Text(title,fontSize=29.sp,fontWeight=FontWeight.Medium,color=white)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                actions.entries.forEachIndexed { i,(label,fn) ->
                    Action(label,if(i==0) Modifier.focusRequester(request) else Modifier, click=fn)
                }
            }
            LaunchedEffect(page) { request.requestFocus() }
            Spacer(Modifier.height(18.dp))
            if (page=="edit") {
                val nameKey=stringPreferencesKey("name-$selected")
                var draft by remember(selected) { mutableStateOf(prefs[nameKey] ?: title) }
                OutlinedTextField(draft,{draft=it.take(18)},singleLine=true,label={Text("显示名称")})
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    Action("保存名称",click={change { if(draft.isNotBlank()) it[nameKey]=draft.trim() };page=""})
                    Action("恢复默认名称和图标",click={
                        change { it.remove(nameKey);it.remove(stringPreferencesKey("icon-$selected")) }
                        page=""
                    })
                }
            }
            if (page=="settings") Text("Spotify 小窗需要通知使用权。授权范围包括其他通知，暮色仅读取 Spotify 媒体会话。",fontSize=15.sp)
            if (page=="apps" || page=="hidden") {
                Text(if(page=="apps") "长按确认可管理应用" else "选择应用即可恢复显示",fontSize=14.sp)
                LazyVerticalGrid(GridCells.Fixed(5),contentPadding=PaddingValues(10.dp),
                    horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    items(entries.filter { (it.pkg in hidden)==(page=="hidden") },key={it.pkg}) { entry ->
                        Action(prefs[stringPreferencesKey("name-"+entry.pkg)] ?: entry.label,icon=customIcons[entry.pkg] ?: entry.icon,click={
                            if(page=="hidden") change { it[hiddenKey]=(hidden-entry.pkg).joinToString("|") }
                            else launch(entry.pkg)
                        },hold=if(page=="apps") ({selected=entry.pkg;page="edit"}) else null)
                    }
                }
            }
        }
    }
}

@Composable internal fun Action(label:String,modifier:Modifier=Modifier,icon:android.graphics.Bitmap?=null,
    wide:Boolean=false, click:()->Unit,hold:(()->Unit)?=null) {
    var active by remember { mutableStateOf(false) }
    val shape=RoundedCornerShape(13.dp)
    Column(modifier.onFocusChanged { active=it.isFocused }.clip(shape)
        .background(if(active) white else Color(0x20ffffff))
        .combinedClickable(onClick=click,onLongClick=hold).padding(14.dp,11.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        if(icon!=null) Image(icon.asImageBitmap(),null,if(wide) Modifier.fillMaxWidth().height(108.dp) else Modifier.size(46.dp))
        Text(label,color=if(active) sheet else white,fontSize=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable private fun Tile(id:String,name:String?,custom:android.graphics.Bitmap?,app:Entry?,wall:Wall?,modifier:Modifier,
    focused:()->Unit,click:()->Unit,hold:(()->Unit)?) {
    var active by remember { mutableStateOf(false) }
    var x by remember { mutableFloatStateOf(0f) }
    val request = remember { FocusRequester() }
    val scale by animateFloatAsState(if(active) 1.07f else 1f,tween(170))
    val shape=RoundedCornerShape(18.dp)
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Box(modifier.size(106.dp,68.dp).onGloballyPositioned { x=it.positionInRoot().x }
            .focusRequester(request).onFocusChanged { active=it.isFocused;if(active) focused() }
            .pointerInput(request) { awaitPointerEventScope { while (true) { if (awaitPointerEvent().type == PointerEventType.Enter) request.requestFocus() } } }
            .scale(scale).then(if(active) Modifier.drawBehind {
                val d=3.dp.toPx()
                drawRoundRect(white,androidx.compose.ui.geometry.Offset(-d,-d),
                    androidx.compose.ui.geometry.Size(size.width+2*d,size.height+2*d),
                    androidx.compose.ui.geometry.CornerRadius(21.dp.toPx()),
                    androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
            } else Modifier).shadow(6.dp,shape).clip(shape)
            .drawBehind {
                wall?.let {
                    drawImage(it.glass.asImageBitmap(),dstOffset=IntOffset(-x.toInt(),-407.dp.roundToPx()),
                        dstSize=IntSize(960.dp.roundToPx(),540.dp.roundToPx()),filterQuality=FilterQuality.Medium)
                }
            }.background(if(active) Color(0x4591bcda) else Color(0x30081723))
            .background(Brush.linearGradient(listOf(Color(0x42ffffff),Color(0x05ffffff),Color(0x20d4efff))))
            .border(1.dp,Brush.linearGradient(listOf(Color(0xbcffffff),Color(0x35ffffff),Color(0xb0ffffff))),shape)
            .combinedClickable(onClick=click,onLongClick=hold),contentAlignment=Alignment.Center) {
            val size=when(id) {ps->53;spotify,ifvod->30;else->25}
            val res=builtins[id]
            if(id=="proxy") Image(painterResource(R.drawable.shield),null,Modifier.size(25.dp),
                colorFilter=ColorFilter.tint(when(name) {
                    "代理 · 通" -> Color(0xff69ffbd)
                    "代理 · 异常" -> Color(0xffffc473)
                    else -> white
                }))
            else if(custom!=null) Image(custom.asImageBitmap(),null,Modifier.size(34.dp))
            else if(res!=null) Image(painterResource(res),null,Modifier.size(size.dp))
            else app?.let { Image(it.icon.asImageBitmap(),null,Modifier.size(34.dp)) }
        }
        Text(name ?: labels[id] ?: app?.label ?: id,Modifier.widthIn(max=92.dp).padding(top=11.dp),
            color=white,fontSize=13.sp,maxLines=1,fontWeight=if(active) FontWeight.Bold else FontWeight.Medium,
            overflow=TextOverflow.Ellipsis)
    }
}

@Composable private fun Song(track:Track,modifier:Modifier) {
    Row(modifier.width(238.dp).background(Color(0x86112630),RoundedCornerShape(18.dp))
        .border(1.dp,Color(0x70ffffff),RoundedCornerShape(18.dp)).padding(10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        val image=Modifier.size(56.dp).clip(RoundedCornerShape(9.dp))
        track.cover?.let {Image(it.asImageBitmap(),null,image)} ?: Image(painterResource(R.drawable.spotify),null,image)
        Column(Modifier.padding(start=12.dp)) {
            Text("Spotify",color=Color(0xff65ffad),fontSize=11.sp)
            Text(track.title,fontSize=16.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(track.artist,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}
