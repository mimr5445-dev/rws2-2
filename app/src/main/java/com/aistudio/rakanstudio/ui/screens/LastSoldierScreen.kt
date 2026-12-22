package com.aistudio.rakanstudio.ui.screens

import androidx.compose.runtime.Composable
import com.aistudio.rakanstudio.studio3d.FilmPlayerScreen
import com.aistudio.rakanstudio.studio3d.Films

/**
 * فيلم «آخر جندي» — يُشغَّل على المحرك الأصلي (rakan3d) عبر مشغّل الأفلام الموحد.
 * كان سابقاً محرّكاً رسومياً مستقلاً (حزمة lastsoldier + Three.js) — الآن جزء متكامل من المحرك الواحد.
 */
@Composable
fun LastSoldierScreen(
    onBack: () -> Unit,
) {
    FilmPlayerScreen(
        title = "آخر جندي",
        scenario = Films.lastSoldier,
        onBack = onBack,
    )
}
