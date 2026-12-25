package com.pardeepshyoran.vimusic.ui.styling

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp

object PillMotion {
    val SheetSpring = spring<Dp>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow
    )
    val FloatSpring = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow
    )
    val ElasticLeadSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMedium
    )
    val ElasticTrailSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessLow
    )
    val CornerSpring = spring<Dp>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMedium
    )
}
