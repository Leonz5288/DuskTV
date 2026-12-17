package dev.dusk.tv

import android.content.Context
import android.graphics.Bitmap
import android.media.*
import android.net.Uri
import android.view.TextureView
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

fun Context.importFilm(uri:Uri):String {
    val movie=File(filesDir,"local-${System.currentTimeMillis()}.mp4")
    val poster=File(movie.path+".jpg")
    try {
        contentResolver.openInputStream(uri)!!.use { input ->
            movie.outputStream().use { out ->
                val buf=ByteArray(65536)
                var size=0L
                while(true) {
                    val n=input.read(buf)
                    if(n<0) break
                    size+=n
                    require(size<=1024L*1024*1024)
                    out.write(buf,0,n)
                }
            }
        }
        MediaMetadataRetriever().use { read ->
            read.setDataSource(movie.path)
            val image=checkNotNull(read.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,720))
            poster.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,92,it)) }
        }
        return poster.name
    } catch(e:Exception) { movie.delete();poster.delete(); throw e }
}

@Composable
fun Film(path:String) {
    key(path) {
        AndroidView(modifier=Modifier.fillMaxSize(),factory={ ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener=object:TextureView.SurfaceTextureListener {
                    var player:MediaPlayer?=null
                    override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int) {
                        val surface=Surface(t)
                        try {
                            val p=MediaPlayer()
                            player=p
                            p.setSurface(surface)
                            p.setDataSource(path)
                            p.setVolume(0f,0f)
                            p.isLooping=true
                            p.setOnErrorListener { _,_,_-> alpha=0f;true }
                            p.setOnPreparedListener {
                                val ratio=it.videoWidth.toFloat()/it.videoHeight.coerceAtLeast(1)/(w.toFloat()/h)
                                scaleX=maxOf(1f,ratio)
                                scaleY=maxOf(1f,1f/ratio)
                                it.start()
                            }
                            p.prepareAsync()
                        } catch(e:Exception) { alpha=0f;player?.release();player=null }
                        finally {surface.release()}
                    }
                    override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean {
                        player?.release();player=null;return true
                    }
                    override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int) {}
                    override fun onSurfaceTextureUpdated(t:SurfaceTexture) {}
                }
            }
        })
    }
}
