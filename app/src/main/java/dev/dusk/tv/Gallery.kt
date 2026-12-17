package dev.dusk.tv

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*


private val bookmarkKey=stringSetPreferencesKey("bookmarks")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val fetching=Dispatchers.IO.limitedParallelism(4)

@Composable
private fun Preview(art:Art,modifier:Modifier) {
    val ctx=LocalContext.current
    var failed by remember(art.preview) { mutableStateOf(false) }
    val picture by produceState<Bitmap?>(null,art.preview) {
        value=null
        value=withContext(fetching) { runCatching { ctx.thumbnail(art) }.getOrNull() }
        failed=value==null
    }
    Box(modifier.background(Color(0xff1f3547)),contentAlignment=Alignment.Center) {
        picture?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
            ?: Text(if(failed)"预览不可用" else "预览加载中",color=Color.LightGray,fontSize=13.sp)
    }
}

@Composable
fun Gallery(prefs:Preferences,applyWall:(String)->Unit,launch:(String)->Unit,close:()->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var source by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("风景") }
    var term by remember { mutableStateOf("风景") }
    var page by remember { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf(emptyList<Art>()) }
    var state by remember { mutableStateOf("") }
    var selection by remember { mutableStateOf<Art?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val saved=prefs[bookmarkKey].orEmpty()
    val grid=rememberLazyGridState()
    val focus=remember { FocusRequester() }
    val tabs=listOf("4K 精选","创意工坊","收藏","本地")
    LaunchedEffect(source,term,page,retry,if(source==2)saved else emptySet<String>()) {
        results=emptyList()
        state="正在加载…"
        try {
            results=withContext(Dispatchers.IO) {
                when(source) {
                    2 -> saved.mapNotNull {runCatching {Art.parse(it)}.getOrNull()}
                    3 -> listOf(Art("coast","纳帕利海岸","coast"),Art("sun","海岸晨光","sun"))+
                        ctx.filesDir.list().orEmpty().filter {it.startsWith("local-")}.sortedDescending().mapIndexed { i,id ->
                            Art(id,when { id.endsWith(".mp4.jpg")->"▶ 视频 · ${i+1}"; id.startsWith("local-wh-")->"4K · "+id.removePrefix("local-wh-"); else->"我的壁纸 · ${i+1}" },id)
                        }
                    else -> searchArt(term,source==1,page)
                }
            }
            state=if(results.isEmpty()) if(source==2) "还没有收藏" else "暂无结果，请换个关键词或使用英文" else ""
            grid.scrollToItem(0)
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { state="加载失败，请检查代理或重试 · "+e.javaClass.simpleName }
    }
    val item=selection
    BackHandler(item!=null) { if(!busy)selection=null }
    LaunchedEffect(item) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(Color(0xf5091927)).padding(38.dp,24.dp)) {
        if(item!=null) {
            Text(item.title,fontSize=23.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                Preview(item,Modifier.width(565.dp).height(318.dp).clip(RoundedCornerShape(16.dp)))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    if(item.link.isNotEmpty()) {
                        Image(remember(item.link){code(item.link).asImageBitmap()},"扫码查看原作",Modifier.size(180.dp))
                        Text(if(item.id.startsWith("steam-")) "扫码在 Steam 查看并订阅作品。需在电脑上下载，再传输兼容视频。" else "扫码查看 Wallhaven 原作与来源",fontSize=15.sp)
                    } else Text("本地壁纸，可离线使用",fontSize=16.sp)
                    Text(status,color=Color(0xff8de7d0),fontSize=14.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                if(item.id.startsWith("steam-")) {
                    Action("打开 Wallpaper Engine",Modifier.focusRequester(focus),click={launch("engine")})
                } else Action(if(busy)"下载中…" else if(item.file.isEmpty())"设为壁纸" else "下载原图并应用",Modifier.focusRequester(focus),click={
                    if(!busy) scope.launch {
                        busy=true
                        try {
                            val id=if(item.file.isEmpty()) item.id else withContext(Dispatchers.IO) { ctx.downloadArt(item) }
                            applyWall(id)
                        } catch(e:Exception) {status="下载失败，请检查网络或选用 30 MB 以内原图"}
                        finally {busy=false}
                    }
                })
                val serialized=item.encode()
                Action(if(serialized in saved)"取消收藏" else "收藏",click={
                    scope.launch { ctx.store.edit { it[bookmarkKey]=if(serialized in saved) saved-serialized else saved+serialized } }
                })
                Action("返回图库",click={if(!busy) selection=null})
            }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("壁纸图库",fontWeight=FontWeight.Medium,fontSize=27.sp,modifier=Modifier.weight(1f))
                tabs.forEachIndexed { i,label ->
                    Action(if(source==i)"● $label" else label,if(source==i)Modifier.focusRequester(focus) else Modifier,
                        click={source=i;page=1;retry++})
                }
                Action("返回主页",click=close)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.height(58.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                when(source) {
                    0,1 -> {
                        OutlinedTextField(input,{input=it.take(60)},Modifier.width(215.dp),singleLine=true,placeholder={Text("搜索壁纸")})
                        Action("搜索",click={term=input.trim();page=1;retry++})
                        for(tag in listOf("航拍","海洋","星空")) Action(tag,click={input=tag;term=tag;page=1;retry++})
                        Spacer(Modifier.weight(1f))
                        Action("上一页",click={if(page>1)page--})
                        Text("$page",fontSize=15.sp)
                        Action("下一页",click={page++})
                    }
                    3 -> {
                        Action("导入图片",click={launch("import")})
                        Action("导入视频",click={launch("video")})
                        Text("本地视频静音循环播放",fontSize=14.sp)
                    }
                    else -> Text("收藏的作品会显示在这里，已下载的原图可从「本地」离线使用。",fontSize=15.sp)
                }
            }
            Text(state.ifBlank { when(source){0->"Wallhaven   /   16∶9   ·   3840 × 2160 及以上";1->"Steam   /   Wallpaper Engine   ·   选择作品扫码查看";else->""} },
                Modifier.padding(vertical=9.dp),color=Color(0xffb4cfdf),fontSize=13.sp)
            LazyVerticalGrid(GridCells.Fixed(4),state=grid,contentPadding=PaddingValues(5.dp),
                horizontalArrangement=Arrangement.spacedBy(15.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                items(results,key={it.id}) { art ->
                    var active by remember { mutableStateOf(false) }
                    val shape=RoundedCornerShape(12.dp)
                    Column(Modifier.onFocusChanged { active=it.isFocused }.border(if(active) 2.dp else 0.dp,
                        if(active)Color.White else Color.Transparent,shape).clip(shape).background(if(active)Color(0xff385267) else Color(0xff152938))
                        .clickable { status="";selection=art }.padding(4.dp)) {
                        Preview(art,Modifier.fillMaxWidth().aspectRatio(16/9f).clip(RoundedCornerShape(9.dp)))
                        Text(art.title,Modifier.padding(6.dp),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
