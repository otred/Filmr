package com.filmr.tv.ui.screens.home
import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.filmr.tv.R
@Composable
fun FilmrLogoImage() {
 val ctx = LocalContext.current
 val bmp = remember {
  val b = BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_inner_raw)
  val w = b.width; val h = b.height; val px = IntArray(w * h)
  b.getPixels(px, 0, w, 0, 0, w, h)
  for (i in px.indices) {
   val c = px[i]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
   val m = maxOf(r, g, bl)
   if (m < 38) px[i] = 0 else if (m < 85) px[i] = (((m - 38) * 255 / 47) shl 24) or (c and 0xFFFFFF)
  }
  Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
 }
 Image(bitmap = bmp, contentDescription = "Filmr", modifier = Modifier.height(44.dp))
}
