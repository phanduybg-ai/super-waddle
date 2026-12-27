package com.vn2000.survey.map

import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex

object CustomTileSources {
    val GOOGLE_SATELLITE: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "GoogleSatellite",
        0,
        21,
        256,
        ".jpg",
        arrayOf(
            "https://mt0.google.com/vt/lyrs=s&hl=vi",
            "https://mt1.google.com/vt/lyrs=s&hl=vi",
            "https://mt2.google.com/vt/lyrs=s&hl=vi",
            "https://mt3.google.com/vt/lyrs=s&hl=vi"
        )
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val z = MapTileIndex.getZoom(pMapTileIndex)
            return "$baseUrl&x=$x&y=$y&z=$z"
        }
    }

    val GOOGLE_HYBRID: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "GoogleHybrid",
        0,
        21,
        256,
        ".jpg",
        arrayOf(
            "https://mt0.google.com/vt/lyrs=y&hl=vi",
            "https://mt1.google.com/vt/lyrs=y&hl=vi",
            "https://mt2.google.com/vt/lyrs=y&hl=vi",
            "https://mt3.google.com/vt/lyrs=y&hl=vi"
        )
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val z = MapTileIndex.getZoom(pMapTileIndex)
            return "$baseUrl&x=$x&y=$y&z=$z"
        }
    }

    val GOOGLE_TERRAIN: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "GoogleTerrain",
        0,
        16,
        256,
        ".jpg",
        arrayOf(
            "https://mt0.google.com/vt/lyrs=p&hl=vi",
            "https://mt1.google.com/vt/lyrs=p&hl=vi",
            "https://mt2.google.com/vt/lyrs=p&hl=vi",
            "https://mt3.google.com/vt/lyrs=p&hl=vi"
        )
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val z = MapTileIndex.getZoom(pMapTileIndex)
            return "$baseUrl&x=$x&y=$y&z=$z"
        }
    }

    val OPEN_TOPO_MAP: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "OpenTopoMap",
        0,
        17,
        256,
        ".png",
        arrayOf(
            "https://a.tile.opentopomap.org/",
            "https://b.tile.opentopomap.org/",
            "https://c.tile.opentopomap.org/"
        )
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val z = MapTileIndex.getZoom(pMapTileIndex)
            return "$baseUrl$z/$x/$y.png"
        }
    }

    val GOOGLE_ROAD: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "GoogleRoad",
        0,
        21,
        256,
        ".png",
        arrayOf(
            "https://mt0.google.com/vt/lyrs=m&hl=vi",
            "https://mt1.google.com/vt/lyrs=m&hl=vi",
            "https://mt2.google.com/vt/lyrs=m&hl=vi",
            "https://mt3.google.com/vt/lyrs=m&hl=vi"
        )
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val z = MapTileIndex.getZoom(pMapTileIndex)
            return "$baseUrl&x=$x&y=$y&z=$z"
        }
    }

    val NAMES = arrayOf(
        "Google Vệ tinh (Satellite)",
        "Google Vệ tinh + Nhãn (Hybrid)",
        "Google Địa hình + Đồng mức (Terrain)",
        "OpenTopoMap (Bản đồ Đồng mức chi tiết)",
        "Google Đường bộ (Road)",
        "OpenStreetMap (OSM)"
    )

    val CONTOUR_OVERLAY_NAMES = arrayOf(
        "OpenTopoMap (Đồng mức chi tiết)",
        "Google Địa hình (Đồng mức + Nhãn VN)"
    )

    fun byIndex(index: Int): ITileSource = when (index) {
        0 -> GOOGLE_SATELLITE
        1 -> GOOGLE_HYBRID
        2 -> GOOGLE_TERRAIN
        3 -> OPEN_TOPO_MAP
        4 -> GOOGLE_ROAD
        else -> TileSourceFactory.MAPNIK
    }

    fun contourSourceByIndex(index: Int): ITileSource = when (index) {
        1 -> GOOGLE_TERRAIN
        else -> OPEN_TOPO_MAP
    }
}
