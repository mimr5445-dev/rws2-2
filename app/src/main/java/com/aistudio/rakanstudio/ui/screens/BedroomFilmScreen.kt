package com.aistudio.rakanstudio.ui.screens

import androidx.compose.runtime.Composable
import com.aistudio.rakanstudio.studio3d.FilmPlayerScreen
import com.aistudio.rakanstudio.studio3d.Films

/**
 * فيلم «معركة الغرفة» — يُشغَّل على المحرك الأصلي (rakan3d) عبر مشغّل الأفلام الموحد.
 * كان سابقاً محرّكاً رسومياً مستقلاً (GLES2 + Web) — الآن جزء متكامل من المحرك الواحد.
 */
@Composable
fun BedroomFilmScreen(
    onBack: () -> Unit,
) {
    FilmPlayerScreen(
        title = "معركة الغرفة",
        scenario = Films.bedroomBattle,
        onBack = onBack,
    )
}
