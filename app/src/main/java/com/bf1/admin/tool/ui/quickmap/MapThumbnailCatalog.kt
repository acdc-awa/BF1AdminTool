package com.bf1.admin.tool.ui.quickmap

import androidx.annotation.DrawableRes
import com.bf1.admin.tool.R

/**
 * BF1 32 张官方地图缩略图本地资源映射（16:9 封面图，存于 drawable-nodpi）。
 */
object MapThumbnailCatalog {
    private val mapDrawables: Map<String, Int> = mapOf(
        "mp_alps" to R.drawable.map_mp_alps,
        "mp_amiens" to R.drawable.map_mp_amiens,
        "mp_beachhead" to R.drawable.map_mp_beachhead,
        "mp_blitz" to R.drawable.map_mp_blitz,
        "mp_bridge" to R.drawable.map_mp_bridge,
        "mp_chateau" to R.drawable.map_mp_chateau,
        "mp_desert" to R.drawable.map_mp_desert,
        "mp_faofortress" to R.drawable.map_mp_faofortress,
        "mp_fields" to R.drawable.map_mp_fields,
        "mp_forest" to R.drawable.map_mp_forest,
        "mp_giant" to R.drawable.map_mp_giant,
        "mp_graveyard" to R.drawable.map_mp_graveyard,
        "mp_harbor" to R.drawable.map_mp_harbor,
        "mp_hell" to R.drawable.map_mp_hell,
        "mp_islands" to R.drawable.map_mp_islands,
        "mp_italiancoast" to R.drawable.map_mp_italiancoast,
        "mp_london" to R.drawable.map_mp_london,
        "mp_mountainfort" to R.drawable.map_mp_mountainfort,
        "mp_naval" to R.drawable.map_mp_naval,
        "mp_offensive" to R.drawable.map_mp_offensive,
        "mp_ravines" to R.drawable.map_mp_ravines,
        "mp_ridge" to R.drawable.map_mp_ridge,
        "mp_river" to R.drawable.map_mp_river,
        "mp_scar" to R.drawable.map_mp_scar,
        "mp_shoveltown" to R.drawable.map_mp_shoveltown,
        "mp_suez" to R.drawable.map_mp_suez,
        "mp_trench" to R.drawable.map_mp_trench,
        "mp_tsaritsyn" to R.drawable.map_mp_tsaritsyn,
        "mp_underworld" to R.drawable.map_mp_underworld,
        "mp_valley" to R.drawable.map_mp_valley,
        "mp_verdun" to R.drawable.map_mp_verdun,
        "mp_volga" to R.drawable.map_mp_volga
    )

    @DrawableRes
    fun drawableFor(mapCode: String): Int? = mapDrawables[mapCode.trim().lowercase()]
}
