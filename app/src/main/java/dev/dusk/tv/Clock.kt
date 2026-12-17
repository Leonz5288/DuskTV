package dev.dusk.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Fixed stroke numerals keep a thin clock on firmware that substitutes font weights.
private val numbers = listOf(
    "M17 1 C-3 1 -3 51 17 51 C37 51 37 1 17 1 Z",
    "M6 12 L19 2 V51",
    "M2 14 C4 -5 32 -3 31 14 C31 25 12 34 2 50 H32",
    "M3 12 C6 -5 31 -1 30 13 Q30 24 16 24 C38 23 36 51 17 51 Q4 51 2 38",
    "M25 51 V2 H23 L1 36 H33",
    "M31 2 H6 L3 24 C11 14 32 17 32 34 C32 55 5 56 2 40",
    "M30 11 C26 -5 2 -4 2 28 C2 59 32 56 32 35 C32 14 4 14 2 34",
    "M1 2 H32 Q14 27 10 51",
    "M17 24 C-1 24 -1 1 17 1 C35 1 35 24 17 24 C-4 24 -4 51 17 51 C38 51 38 24 17 24 Z",
    "M4 41 C9 59 32 54 32 24 C32 -6 2 -6 2 17 C2 38 30 38 32 18"
).map { PathParser().parsePathString(it).toPath() }

@Composable
fun Clock(value: String) {
    Canvas(Modifier.size(164.dp,78.dp)) {
        scale(1.dp.toPx(),pivot=androidx.compose.ui.geometry.Offset.Zero) {
            var x=1f
            value.forEach { digit ->
                translate(x,12f) {
                    if(digit==':') {
                        for(y in listOf(17f,41f)) drawCircle(Color.White,1.65f,androidx.compose.ui.geometry.Offset(5f,y))
                    } else drawPath(numbers[digit.digitToInt()],Color.White,style=Stroke(1.9f))
                }
                x+=if(digit==':') 12f else 38f
            }
        }
    }
}
