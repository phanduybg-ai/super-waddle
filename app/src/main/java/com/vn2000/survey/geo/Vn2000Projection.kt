package com.vn2000.survey.geo

import kotlin.math.*

data class Vn2000Zone(
    val name: String,
    val centralMeridianDeg: Double,
    val scaleFactor: Double = 0.9999
)

data class Vn2000Params(
    val zoneName: String = "Lai Châu (103°00' - Múi 3°)",
    val centralMeridianDeg: Double = 103.0,
    val scaleFactor: Double = 0.9999,
    val falseEasting: Double = 500000.0,
    val falseNorthing: Double = 0.0,
    // Official Decision 05/2007/QD-BTNMT (VN-2000 -> WGS84, PROJ Position Vector)
    val dx: Double = -191.90441429,
    val dy: Double = -39.30318279,
    val dz: Double = -111.45032835,
    val rxArcSec: Double = -0.00928836,
    val ryArcSec: Double = 0.01975479,
    val rzArcSec: Double = -0.00427372,
    val dsPpm: Double = 0.252906278,
    // Standard Vietnam AutoCAD convention: DXF X = Y_VN2000 (Easting), DXF Y = X_VN2000 (Northing)
    val cadSwapXY: Boolean = true
)

data class Vn2000Coord(
    val xNorthing: Double,
    val yEasting: Double,
    val h: Double
)

data class Wgs84Coord(
    val lat: Double,
    val lon: Double,
    val alt: Double = 0.0
)

object Vn2000Projection {
    private const val A = 6378137.0
    private const val F = 1.0 / 298.257223563
    private const val E2 = 2.0 * F - F * F
    private const val EP2 = E2 / (1.0 - E2)

    val ZONES: List<Vn2000Zone> = listOf(
        Vn2000Zone("Lai Châu (103°00' - Múi 3°)", 103.0, 0.9999),
        Vn2000Zone("Điện Biên (103°00' - Múi 3°)", 103.0, 0.9999),
        Vn2000Zone("Sơn La (104°00' - Múi 3°)", 104.0, 0.9999),
        Vn2000Zone("Lào Cai (104°45' - Múi 3°)", 104.75, 0.9999),
        Vn2000Zone("Yên Bái (104°45' - Múi 3°)", 104.75, 0.9999),
        Vn2000Zone("Phú Thọ (104°45' - Múi 3°)", 104.75, 0.9999),
        Vn2000Zone("Hà Nội (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Hòa Bình (106°00' - Múi 3°)", 106.0, 0.9999),
        Vn2000Zone("Tuyên Quang (106°00' - Múi 3°)", 106.0, 0.9999),
        Vn2000Zone("Hà Giang (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Cao Bằng (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Bắc Kạn (106°30' - Múi 3°)", 106.5, 0.9999),
        Vn2000Zone("Thái Nguyên (106°30' - Múi 3°)", 106.5, 0.9999),
        Vn2000Zone("Bắc Giang (107°00' - Múi 3°)", 107.0, 0.9999),
        Vn2000Zone("Lạng Sơn (107°15' - Múi 3°)", 107.25, 0.9999),
        Vn2000Zone("Quảng Ninh (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("Vĩnh Phúc (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Bắc Ninh (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Hải Dương (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Hải Phòng (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Hưng Yên (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Thái Bình (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Hà Nam (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Nam Định (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Ninh Bình (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Thanh Hóa (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Nghệ An (104°45' - Múi 3°)", 104.75, 0.9999),
        Vn2000Zone("Hà Tĩnh (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Quảng Bình (106°00' - Múi 3°)", 106.0, 0.9999),
        Vn2000Zone("Quảng Trị (106°15' - Múi 3°)", 106.25, 0.9999),
        Vn2000Zone("Thừa Thiên Huế (107°00' - Múi 3°)", 107.0, 0.9999),
        Vn2000Zone("Đà Nẵng (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("Quảng Nam (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("Quảng Ngãi (108°00' - Múi 3°)", 108.0, 0.9999),
        Vn2000Zone("Bình Định (108°15' - Múi 3°)", 108.25, 0.9999),
        Vn2000Zone("Phú Yên (108°30' - Múi 3°)", 108.5, 0.9999),
        Vn2000Zone("Khánh Hòa (108°15' - Múi 3°)", 108.25, 0.9999),
        Vn2000Zone("Ninh Thuận (108°15' - Múi 3°)", 108.25, 0.9999),
        Vn2000Zone("Bình Thuận (108°30' - Múi 3°)", 108.5, 0.9999),
        Vn2000Zone("Kon Tum (107°30' - Múi 3°)", 107.5, 0.9999),
        Vn2000Zone("Gia Lai (108°30' - Múi 3°)", 108.5, 0.9999),
        Vn2000Zone("Đắk Lắk (108°30' - Múi 3°)", 108.5, 0.9999),
        Vn2000Zone("Đắk Nông (108°30' - Múi 3°)", 108.5, 0.9999),
        Vn2000Zone("Lâm Đồng (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("TP. Hồ Chí Minh (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Bình Dương (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Đồng Nai (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("Bà Rịa - Vũng Tàu (107°45' - Múi 3°)", 107.75, 0.9999),
        Vn2000Zone("Bình Phước (106°15' - Múi 3°)", 106.25, 0.9999),
        Vn2000Zone("Tây Ninh (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Long An (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Tiền Giang (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Bến Tre (105°45' - Múi 3°)", 105.75, 0.9999),
        Vn2000Zone("Trà Vinh (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Vĩnh Long (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Đồng Tháp (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("An Giang (104°45' - Múi 3°)", 104.75, 0.9999),
        Vn2000Zone("Kiên Giang (104°30' - Múi 3°)", 104.5, 0.9999),
        Vn2000Zone("Cần Thơ (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Hậu Giang (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Sóc Trăng (105°30' - Múi 3°)", 105.5, 0.9999),
        Vn2000Zone("Bạc Liêu (105°00' - Múi 3°)", 105.0, 0.9999),
        Vn2000Zone("Cà Mau (104°30' - Múi 3°)", 104.5, 0.9999),
        Vn2000Zone("VN-2000 Múi 6° (KTT 105°00' - 48N)", 105.0, 0.9996),
        Vn2000Zone("VN-2000 Múi 6° (KTT 111°00' - 49N)", 111.0, 0.9996)
    )

    private fun geodeticToEcef(latDeg: Double, lonDeg: Double, h: Double): Triple<Double, Double, Double> {
        val lat = Math.toRadians(latDeg)
        val lon = Math.toRadians(lonDeg)
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val n = A / sqrt(1.0 - E2 * sinLat * sinLat)
        val x = (n + h) * cosLat * cos(lon)
        val y = (n + h) * cosLat * sin(lon)
        val z = (n * (1.0 - E2) + h) * sinLat
        return Triple(x, y, z)
    }

    private fun ecefToGeodetic(x: Double, y: Double, z: Double): Triple<Double, Double, Double> {
        val lon = atan2(y, x)
        val p = hypot(x, y)
        var lat = atan2(z, p * (1.0 - E2))
        for (i in 0 until 10) {
            val sinLat = sin(lat)
            val n = A / sqrt(1.0 - E2 * sinLat * sinLat)
            val latNext = atan2(z + E2 * n * sinLat, p)
            if (abs(latNext - lat) < 1e-13) {
                lat = latNext
                break
            }
            lat = latNext
        }
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val n = A / sqrt(1.0 - E2 * sinLat * sinLat)
        val h = if (abs(cosLat) > 1e-10) {
            p / cosLat - n
        } else {
            abs(z) / abs(sinLat) - n * (1.0 - E2)
        }
        return Triple(Math.toDegrees(lat), Math.toDegrees(lon), h)
    }

    private fun helmertVn2000ToWgs84(x: Double, y: Double, z: Double, p: Vn2000Params): Triple<Double, Double, Double> {
        val rx = p.rxArcSec * PI / (180.0 * 3600.0)
        val ry = p.ryArcSec * PI / (180.0 * 3600.0)
        val rz = p.rzArcSec * PI / (180.0 * 3600.0)
        val s = 1.0 + p.dsPpm * 1e-6
        val xw = p.dx + s * (x - rz * y + ry * z)
        val yw = p.dy + s * (rz * x + y - rx * z)
        val zw = p.dz + s * (-ry * x + rx * y + z)
        return Triple(xw, yw, zw)
    }

    private fun helmertWgs84ToVn2000(xw: Double, yw: Double, zw: Double, p: Vn2000Params): Triple<Double, Double, Double> {
        val rx = p.rxArcSec * PI / (180.0 * 3600.0)
        val ry = p.ryArcSec * PI / (180.0 * 3600.0)
        val rz = p.rzArcSec * PI / (180.0 * 3600.0)
        val s = 1.0 + p.dsPpm * 1e-6
        val bx = (xw - p.dx) / s
        val by = (yw - p.dy) / s
        val bz = (zw - p.dz) / s

        val m00 = 1.0; val m01 = -rz; val m02 = ry
        val m10 = rz;  val m11 = 1.0; val m12 = -rx
        val m20 = -ry; val m21 = rx;  val m22 = 1.0

        val det = m00 * (m11 * m22 - m12 * m21) -
            m01 * (m10 * m22 - m12 * m20) +
            m02 * (m10 * m21 - m11 * m20)

        val xv = (bx * (m11 * m22 - m12 * m21) - m01 * (by * m22 - m12 * bz) + m02 * (by * m21 - m11 * bz)) / det
        val yv = (m00 * (by * m22 - m12 * bz) - bx * (m10 * m22 - m12 * m20) + m02 * (m10 * bz - by * m20)) / det
        val zv = (m00 * (m11 * bz - by * m21) - m01 * (m10 * bz - by * m20) + bx * (m10 * m21 - m11 * m20)) / det
        return Triple(xv, yv, zv)
    }

    private fun tmForward(latDeg: Double, lonDeg: Double, lon0Deg: Double, k0: Double, fe: Double, fn: Double): Pair<Double, Double> {
        val lat = Math.toRadians(latDeg)
        val lon = Math.toRadians(lonDeg)
        val lon0 = Math.toRadians(lon0Deg)
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val tanLat = tan(lat)
        val n = A / sqrt(1.0 - E2 * sinLat * sinLat)
        val t = tanLat * tanLat
        val c = EP2 * cosLat * cosLat
        val aa = cosLat * (lon - lon0)
        val e4 = E2 * E2
        val e6 = e4 * E2

        val m = A * (
            (1.0 - E2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * lat -
                (3.0 * E2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * sin(2.0 * lat) +
                (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * sin(4.0 * lat) -
                (35.0 * e6 / 3072.0) * sin(6.0 * lat)
            )

        val aa2 = aa * aa
        val aa3 = aa2 * aa
        val aa4 = aa2 * aa2
        val aa5 = aa4 * aa
        val aa6 = aa4 * aa2

        val easting = fe + k0 * n * (
            aa + (1.0 - t + c) * aa3 / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * EP2) * aa5 / 120.0
            )
        val northing = fn + k0 * (
            m + n * tanLat * (
                aa2 / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * aa4 / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * EP2) * aa6 / 720.0
                )
            )
        return Pair(northing, easting)
    }

    private fun tmInverse(northing: Double, easting: Double, lon0Deg: Double, k0: Double, fe: Double, fn: Double): Pair<Double, Double> {
        val e1 = (1.0 - sqrt(1.0 - E2)) / (1.0 + sqrt(1.0 - E2))
        val e4 = E2 * E2
        val e6 = e4 * E2
        val m = (northing - fn) / k0
        val mu = m / (A * (1.0 - E2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0))
        val e1_2 = e1 * e1
        val e1_3 = e1_2 * e1
        val e1_4 = e1_2 * e1_2

        val phi1 = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1_3 / 32.0) * sin(2.0 * mu) +
            (21.0 * e1_2 / 16.0 - 55.0 * e1_4 / 32.0) * sin(4.0 * mu) +
            (151.0 * e1_3 / 96.0) * sin(6.0 * mu) +
            (1097.0 * e1_4 / 512.0) * sin(8.0 * mu)

        val sinP = sin(phi1)
        val cosP = cos(phi1)
        val tanP = tan(phi1)
        val c1 = EP2 * cosP * cosP
        val t1 = tanP * tanP
        val n1 = A / sqrt(1.0 - E2 * sinP * sinP)
        val r1 = A * (1.0 - E2) / (1.0 - E2 * sinP * sinP).pow(1.5)
        val d = (easting - fe) / (n1 * k0)

        val d2 = d * d
        val d3 = d2 * d
        val d4 = d2 * d2
        val d5 = d4 * d
        val d6 = d4 * d2

        val lat = phi1 - (n1 * tanP / r1) * (
            d2 / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * EP2) * d4 / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * EP2 - 3.0 * c1 * c1) * d6 / 720.0
            )
        val lon = Math.toRadians(lon0Deg) + (
            d -
                (1.0 + 2.0 * t1 + c1) * d3 / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * EP2 + 24.0 * t1 * t1) * d5 / 120.0
            ) / cosP
        return Pair(Math.toDegrees(lat), Math.toDegrees(lon))
    }

    fun wgs84ToVn2000(lat: Double, lon: Double, alt: Double, params: Vn2000Params): Vn2000Coord {
        val (xw, yw, zw) = geodeticToEcef(lat, lon, alt)
        val (xv, yv, zv) = helmertWgs84ToVn2000(xw, yw, zw, params)
        val (latV, lonV, hV) = ecefToGeodetic(xv, yv, zv)
        val (northing, easting) = tmForward(latV, lonV, params.centralMeridianDeg, params.scaleFactor, params.falseEasting, params.falseNorthing)
        return Vn2000Coord(northing, easting, hV)
    }

    fun vn2000ToWgs84(xNorthing: Double, yEasting: Double, h: Double, params: Vn2000Params): Wgs84Coord {
        val (latV, lonV) = tmInverse(xNorthing, yEasting, params.centralMeridianDeg, params.scaleFactor, params.falseEasting, params.falseNorthing)
        val (xv, yv, zv) = geodeticToEcef(latV, lonV, h)
        val (xw, yw, zw) = helmertVn2000ToWgs84(xv, yv, zv, params)
        val (latW, lonW, altW) = ecefToGeodetic(xw, yw, zw)
        return Wgs84Coord(latW, lonW, altW)
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2.0 * r * asin(min(1.0, sqrt(a)))
    }

    fun polylineLengthVn2000(points: List<Wgs84Coord>, params: Vn2000Params): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        var prev = wgs84ToVn2000(points[0].lat, points[0].lon, points[0].alt, params)
        for (i in 1 until points.size) {
            val curr = wgs84ToVn2000(points[i].lat, points[i].lon, points[i].alt, params)
            total += hypot(curr.xNorthing - prev.xNorthing, curr.yEasting - prev.yEasting)
            prev = curr
        }
        return total
    }

    fun polygonAreaVn2000(points: List<Wgs84Coord>, params: Vn2000Params): Double {
        if (points.size < 3) return 0.0
        val vn = points.map { wgs84ToVn2000(it.lat, it.lon, it.alt, params) }
        var sum = 0.0
        for (i in vn.indices) {
            val j = (i + 1) % vn.size
            sum += (vn[i].yEasting * vn[j].xNorthing) - (vn[j].yEasting * vn[i].xNorthing)
        }
        return abs(sum) * 0.5
    }
}
