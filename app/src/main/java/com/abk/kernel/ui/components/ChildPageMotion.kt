package com.abk.kernel.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MotionScheme

const val CHILD_PAGE_NAV_EXIT_DELAY_MS = 0L

suspend fun Animatable<Float, *>.animateBottomNavForChildPage(
    childPageVisible: Boolean,
    motionScheme: MotionScheme,
) {
    animateTo(
        if (childPageVisible) 0f else 1f,
        if (childPageVisible) motionScheme.fastSpatialSpec() else motionScheme.defaultSpatialSpec()
    )
}
