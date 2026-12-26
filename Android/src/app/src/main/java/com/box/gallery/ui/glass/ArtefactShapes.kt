package com.box.gallery.ui.glass

import androidx.compose.ui.unit.Dp
import com.kyant.shapes.RoundedCornerStyle

val Capsule = com.kyant.shapes.Capsule(RoundedCornerStyle.Circular)
val ChromeCapsule = com.kyant.shapes.Capsule
fun RoundedRectangle(radius: Dp) = com.kyant.shapes.RoundedRectangle(radius, RoundedCornerStyle.Circular)
fun Squircle(radius: Dp) = com.kyant.shapes.RoundedRectangle(radius, RoundedCornerStyle.Continuous)
