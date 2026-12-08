package com.nesstation.app.ui.home

import androidx.compose.ui.graphics.Color
import com.nesstation.app.core.model.GameEntry

object HomeSamples {
    val recents: List<GameEntry> = listOf(
        GameEntry("1", "Super Mario Bros", "Super Mario Bros", Color(0xFFE74C3C)),
        GameEntry("2", "Contra", "Contra", Color(0xFF27AE60)),
        GameEntry("3", "Adventure Island", "Adventure Island", Color(0xFF3498DB)),
        GameEntry("4", "Castlevania", "Castlevania", Color(0xFF8E44AD)),
        GameEntry("5", "Tartarugas Ninja", "TMNT", Color(0xFFE67E22)),
        GameEntry("6", "Final Fantasy", "Final Fantasy", Color(0xFF1ABC9C))
    )
    val featured: List<GameEntry> = listOf(
        GameEntry("f1", "The Legend of Zelda", "Zelda", Color(0xFF2ECC71)),
        GameEntry("f2", "Metroid", "Metroid", Color(0xFF9B59B6)),
        GameEntry("f3", "Mega Man", "Mega Man", Color(0xFF3498DB)),
        GameEntry("f4", "Double Dragon", "Double Dragon", Color(0xFFE74C3C)),
        GameEntry("f5", "Kunio-kun", "Kunio-kun", Color(0xFFE67E22)),
        GameEntry("f6", "Pac-Man", "Pac-Man", Color(0xFFF1C40F))
    )
}
