package com.vn2000.survey

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.vn2000.survey.databinding.ActivityMainBinding
import com.vn2000.survey.geo.Vn2000Params
import com.vn2000.survey.geo.Vn2000Projection
import com.vn2000.survey.geo.Wgs84Coord
import com.vn2000.survey.io.FormatHandlers
import com.vn2000.survey.io.PhotoWatermarkHelper
import com.vn2000.survey.io.WatermarkMeta
import com.vn2000.survey.map.CustomTileSources
import com.vn2000.survey.model.ContourConfig
import com.vn2000.survey.model.ImportedLayer
import com.vn2000.survey.model.SurveyPoint
import com.vn2000.survey.model.SurveyStorage
import com.vn2000.survey.model.SurveyTrack
import com.vn2000.survey.model.TrackPoint
import com.vn2000.survey.model.TrackingConfig
import com.vn2000.survey.service.TrackingService
import com.vn2000.survey.service.TrackingState
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.compass.CompassOverlay
import org.osmdroid.views.overlay.compass.InternalCompassOrientationProvider
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var fusedClient: FusedLocationProviderClient
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private var uiLocationCallback: LocationCallback? = null
    private var myLocationOverlay: MyLocationNewOverlay? = null

    private var vnParams: Vn2000Params = Vn2000Params()
    private var trackingConfig: TrackingConfig = TrackingConfig()
    private var contourConfig: ContourConfig = ContourConfig()
    private var currentMapType: Int = 1 // Google Hybrid default

    // Contour Overlay (optional semi-transparent topographic contours over satellite)
    private var contourTileProvider: MapTileProviderBasic? = null
    private var contourOverlay: TilesOverlay? = null

    private val surveyPoints = mutableListOf<SurveyPoint>()
    private val surveyTracks = mutableListOf<SurveyTrack>()
    private val importedLayers = mutableListOf<ImportedLayer>()

    private var lastLocation: Location? = null
    private var hasCenteredOnGps = false
    private var useCrosshairCoord = false

    // Measure mode state
    private var isMeasureMode = false
    private val measurePoints = mutableListOf<GeoPoint>()

    // Dynamic overlays
    private val dataOverlays = mutableListOf<org.osmdroid.views.overlay.Overlay>()
    private var liveTrackPolyline: Polyline? = null

    // Camera capture helper
    private var pendingRawPhotoFile: File? = null
    private var pendingRawPhotoCallback: ((File) -> Unit)? = null

    // Export SAF state
    private var pendingExportFormat: String = "DXF"

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocationPermission()) {
            startUiLocationUpdates()
            enableMyLocationOverlay()
        } else {
            Toast.makeText(this, "Cần cấp quyền Vị trí (GPS) để định vị và Tracking!", Toast.LENGTH_LONG).show()
        }
    }

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingRawPhotoFile
        val cb = pendingRawPhotoCallback
        pendingRawPhotoFile = null
        pendingRawPhotoCallback = null
        if (ok && f != null && f.exists()) {
            cb?.invoke(f)
        }
    }

    private val importFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) handleImportUri(uri)
    }

    private val exportFileLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) handleExportToUri(uri, pendingExportFormat)
    }

    private val trackingListener: () -> Unit = {
        runOnUiThread {
            TrackingState.lastLocation?.let { lastLocation = it }
            updateTrackingUi()
            updateHud()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cfg = Configuration.getInstance()
        cfg.load(applicationContext, getSharedPreferences("osmdroid_prefs", MODE_PRIVATE))
        cfg.userAgentValue = packageName
        val tileCache = File(filesDir, "osmdroid_tiles")
        if (!tileCache.exists()) tileCache.mkdirs()
        cfg.osmdroidTileCache = tileCache

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        fusedClient = LocationServices.getFusedLocationProviderClient(this)

        vnParams = SurveyStorage.loadParams(this)
        trackingConfig = SurveyStorage.loadTrackingConfig(this)
        contourConfig = SurveyStorage.loadContourConfig(this)
        currentMapType = SurveyStorage.loadMapType(this)
        val loaded = SurveyStorage.loadData(this)
        surveyPoints.addAll(loaded.first)
        surveyTracks.addAll(loaded.second)

        setupMap()
        setupButtons()
        updateZoneHeader()
        applyContourOverlay()
        redrawAllOverlays()
        updateTrackingUi()
        requestPermissionsIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        TrackingState.addListener(trackingListener)
        if (hasLocationPermission()) {
            startUiLocationUpdates()
        }
        updateTrackingUi()
        updateHud()
    }

    override fun onPause() {
        super.onPause()
        binding.mapView.onPause()
        TrackingState.removeListener(trackingListener)
        stopUiLocationUpdates()
    }

    override fun onDestroy() {
        contourTileProvider?.detach()
        bgExecutor.shutdown()
        super.onDestroy()
    }

    private fun setupMap() {
        val map = binding.mapView
        map.setTileSource(CustomTileSources.byIndex(currentMapType))
        map.setMultiTouchControls(true)
        map.isTilesScaledToDpi = true
        map.minZoomLevel = 4.0
        map.maxZoomLevel = 21.0

        // Default center: TP Lai Chau (22.3964, 103.4702)
        map.controller.setZoom(16.0)
        map.controller.setCenter(GeoPoint(22.3964, 103.4702))

        val scaleBar = ScaleBarOverlay(map).apply {
            setCentred(false)
            setScaleBarOffset(24, 210)
        }
        map.overlays.add(scaleBar)

        val compass = CompassOverlay(this, InternalCompassOrientationProvider(this), map).apply {
            enableCompass()
        }
        map.overlays.add(compass)

        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (isMeasureMode) {
                    measurePoints.add(p)
                    redrawAllOverlays()
                    updateMeasureBanner()
                    return true
                }
                return false
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })
        map.overlays.add(0, eventsOverlay)

        liveTrackPolyline = Polyline(map).apply {
            outlinePaint.color = Color.parseColor("#FF1744")
            outlinePaint.strokeWidth = 8f
        }
        map.overlays.add(liveTrackPolyline)

        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                if (useCrosshairCoord) updateHud()
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                if (useCrosshairCoord) updateHud()
                return false
            }
        })
    }

    private fun enableMyLocationOverlay() {
        if (myLocationOverlay != null) return
        val overlay = MyLocationNewOverlay(GpsMyLocationProvider(this), binding.mapView)
        overlay.enableMyLocation()
        binding.mapView.overlays.add(overlay)
        myLocationOverlay = overlay
    }

    private fun setupButtons() {
        binding.tvCoordSourceToggle.setOnClickListener {
            useCrosshairCoord = !useCrosshairCoord
            binding.tvCoordSourceToggle.text = if (useCrosshairCoord) "NGUỒN: TÂM +" else "NGUỒN: GPS"
            binding.tvCoordSourceToggle.setBackgroundColor(
                Color.parseColor(if (useCrosshairCoord) "#E65100" else "#0D47A1")
            )
            updateHud()
        }

        // Quick Watermarked Field Camera Button
        binding.btnQuickCamera.setOnClickListener { startQuickWatermarkedPhoto() }

        binding.btnMyLocation.setOnClickListener {
            val loc = lastLocation
            if (loc != null) {
                binding.mapView.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
                if (binding.mapView.zoomLevelDouble < 17.0) {
                    binding.mapView.controller.setZoom(18.0)
                }
            } else {
                Toast.makeText(this, "Đang chờ tín hiệu GPS...", Toast.LENGTH_SHORT).show()
                requestPermissionsIfNeeded()
            }
        }

        // Contour Lines Toggle (short click = ON/OFF, long click = Contour Options)
        binding.btnContourToggle.setOnClickListener {
            contourConfig = contourConfig.copy(enabled = !contourConfig.enabled)
            SurveyStorage.saveContourConfig(this, contourConfig)
            applyContourOverlay()
            val msg = if (contourConfig.enabled) {
                "Đã BẬT lớp Đường đồng mức (${contourConfig.opacityPercent}%). Nhấn giữ nút để chỉnh độ đậm."
            } else {
                "Đã TẮT lớp Đường đồng mức."
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        binding.btnContourToggle.setOnLongClickListener {
            showContourOptionsDialog()
            true
        }

        binding.btnMapLayers.setOnClickListener { showMapLayerDialog() }
        binding.btnOfflineDownload.setOnClickListener { showOfflineDownloadDialog() }
        binding.btnSettings.setOnClickListener { showSettingsDialog() }

        binding.btnAddPoint.setOnClickListener { showAddWaypointDialog() }
        binding.btnTracking.setOnClickListener { handleTrackingButtonClick() }
        binding.btnMeasure.setOnClickListener { toggleMeasureMode() }
        binding.btnImportExport.setOnClickListener { showImportExportDialog() }
        binding.btnDataList.setOnClickListener { showDataListDialog() }

        // Tracking Banner Buttons
        binding.btnPauseTrack.setOnClickListener {
            val action = if (TrackingState.isPaused) TrackingService.ACTION_RESUME else TrackingService.ACTION_PAUSE
            sendTrackingCommand(action)
        }
        binding.btnStopSaveTrack.setOnClickListener { showSaveTrackDialog() }
        binding.btnCancelTrack.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Hủy tuyến đang ghi?")
                .setMessage("Toàn bộ ${TrackingState.points.size} điểm vừa ghi sẽ bị xóa.")
                .setPositiveButton("Hủy bỏ") { _, _ ->
                    sendTrackingCommand(TrackingService.ACTION_STOP)
                    TrackingState.clear()
                    updateTrackingUi()
                }
                .setNegativeButton("Tiếp tục ghi", null)
                .show()
        }

        // Measure Banner Buttons
        binding.btnMeasureAddCenter.setOnClickListener {
            val c = binding.mapView.mapCenter
            measurePoints.add(GeoPoint(c.latitude, c.longitude))
            redrawAllOverlays()
            updateMeasureBanner()
        }
        binding.btnMeasureUndo.setOnClickListener {
            if (measurePoints.isNotEmpty()) {
                measurePoints.removeAt(measurePoints.size - 1)
                redrawAllOverlays()
                updateMeasureBanner()
            }
        }
        binding.btnMeasureSave.setOnClickListener { showSaveMeasureDialog() }
        binding.btnMeasureClose.setOnClickListener {
            isMeasureMode = false
            measurePoints.clear()
            binding.measureBanner.visibility = View.GONE
            redrawAllOverlays()
        }
    }

    // ==================== CONTOUR LINES OVERLAY ====================
    private fun applyContourOverlay() {
        val map = binding.mapView
        contourOverlay?.let { map.overlays.remove(it) }
        contourTileProvider?.detach()
        contourOverlay = null
        contourTileProvider = null

        if (contourConfig.enabled) {
            val tileSource = CustomTileSources.contourSourceByIndex(contourConfig.sourceIndex)
            val provider = MapTileProviderBasic(applicationContext, tileSource)
            val alpha = (contourConfig.opacityPercent.coerceIn(20, 100) / 100f)
            val cm = ColorMatrix().apply { setScale(1f, 1f, 1f, alpha) }
            val overlay = TilesOverlay(provider, applicationContext).apply {
                loadingBackgroundColor = Color.TRANSPARENT
                loadingLineColor = Color.TRANSPARENT
                setColorFilter(ColorMatrixColorFilter(cm))
            }
            // Insert right above MapEventsOverlay (index 0) and below markers/tracks
            val insertIdx = if (map.overlays.isNotEmpty()) 1 else 0
            map.overlays.add(insertIdx, overlay)
            contourTileProvider = provider
            contourOverlay = overlay
            binding.btnContourToggle.setBackgroundResource(R.drawable.bg_fab_active)
        } else {
            binding.btnContourToggle.setBackgroundResource(R.drawable.bg_fab_circle)
        }
        map.invalidate()
    }

    private fun showContourOptionsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val cbEnable = CheckBox(this).apply {
            text = "Hiển thị lớp phủ Đường đồng mức chồng lên bản đồ"
            isChecked = contourConfig.enabled
        }
        box.addView(cbEnable)

        box.addView(TextView(this).apply {
            text = "Nguồn dữ liệu Đường đồng mức:"
            setPadding(0, 16, 0, 6)
        })
        val spSource = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, CustomTileSources.CONTOUR_OVERLAY_NAMES)
            setSelection(contourConfig.sourceIndex.coerceIn(0, CustomTileSources.CONTOUR_OVERLAY_NAMES.lastIndex))
        }
        box.addView(spSource)

        val opacityLevels = arrayOf("35% (Mờ nhẹ - nhìn rõ ảnh vệ tinh)", "50% (Cân bằng - khuyên dùng)", "70% (Đậm rõ đồng mức)", "100% (Phủ kín)")
        val opacityValues = intArrayOf(35, 50, 70, 100)
        box.addView(TextView(this).apply {
            text = "Độ đậm lớp Đường đồng mức:"
            setPadding(0, 16, 0, 6)
        })
        val spOpacity = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opacityLevels)
            val curIdx = opacityValues.indexOfFirst { it >= contourConfig.opacityPercent }.let { if (it < 0) 1 else it }
            setSelection(curIdx)
        }
        box.addView(spOpacity)

        AlertDialog.Builder(this)
            .setTitle("Tùy chọn Đường đồng mức")
            .setView(box)
            .setPositiveButton("Áp dụng") { _, _ ->
                contourConfig = ContourConfig(
                    enabled = cbEnable.isChecked,
                    sourceIndex = spSource.selectedItemPosition,
                    opacityPercent = opacityValues[spOpacity.selectedItemPosition]
                )
                SurveyStorage.saveContourConfig(this, contourConfig)
                applyContourOverlay()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    // ==================== QUICK WATERMARKED PHOTO CAMERA ====================
    private fun getCurrentCaptureCoord(): QuadCoord {
        return if (useCrosshairCoord || lastLocation == null) {
            val c = binding.mapView.mapCenter
            QuadCoord(c.latitude, c.longitude, 0.0, 0f, true)
        } else {
            val loc = lastLocation!!
            QuadCoord(loc.latitude, loc.longitude, loc.altitude, loc.accuracy, false)
        }
    }

    private data class QuadCoord(
        val lat: Double,
        val lon: Double,
        val alt: Double,
        val acc: Float,
        val isCrosshair: Boolean
    )

    private fun startQuickWatermarkedPhoto() {
        val coord = getCurrentCaptureCoord()
        val captureTime = System.currentTimeMillis()
        launchRawCamera { rawFile ->
            showWatermarkConfirmDialog(
                rawFile = rawFile,
                coord = coord,
                captureTime = captureTime,
                initialNote = "",
                autoCreatePointDefault = true,
                onSaved = { savedPath, fileName, locText, note, createPoint, pointName ->
                    if (createPoint) {
                        surveyPoints.add(
                            SurveyPoint(
                                name = pointName,
                                lat = coord.lat,
                                lon = coord.lon,
                                alt = coord.alt,
                                accuracy = coord.acc,
                                locationText = locText,
                                note = note,
                                photoPath = savedPath,
                                timestamp = captureTime
                            )
                        )
                        SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                        redrawAllOverlays()
                    }
                    Toast.makeText(
                        this,
                        "Đã lưu ảnh có dấu tọa độ:\n$fileName\n(Thư viện Pictures/VN2000Survey)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    private fun showWatermarkConfirmDialog(
        rawFile: File,
        coord: QuadCoord,
        captureTime: Long,
        initialNote: String,
        autoCreatePointDefault: Boolean,
        onSaved: (savedPath: String, fileName: String, locText: String, note: String, createPoint: Boolean, pointName: String) -> Unit
    ) {
        val vn = Vn2000Projection.wgs84ToVn2000(coord.lat, coord.lon, coord.alt, vnParams)
        val timeDisplay = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(Date(captureTime))
        val stampPreview = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(captureTime))

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 20, 44, 12)
        }

        // Small preview image
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val thumb = BitmapFactory.decodeFile(rawFile.absolutePath, opts)
            if (thumb != null) {
                val iv = ImageView(this).apply {
                    setImageBitmap(thumb)
                    adjustViewBounds = true
                    maxHeight = 360
                }
                container.addView(iv)
            }
        } catch (_: Exception) {
        }

        val tvInfo = TextView(this).apply {
            text = String.format(
                Locale.US,
                "Thời gian: %s\nVN-2000: X = %.3f | Y = %.3f | H = %.1fm",
                timeDisplay, vn.xNorthing, vn.yEasting, coord.alt
            )
            textSize = 12f
            setPadding(0, 12, 0, 8)
        }
        container.addView(tvInfo)

        // Prefix input (persistent!)
        container.addView(TextView(this).apply {
            text = "Tiền tố tên file ảnh (tự lưu cho lần sau):"
            textSize = 12f
        })
        val savedPrefix = SurveyStorage.loadPhotoPrefix(this)
        val etPrefix = EditText(this).apply {
            hint = "VD: Km3_SatLo, CongHop, TuyenA..."
            setText(savedPrefix)
        }
        container.addView(etPrefix)

        val tvFilePreview = TextView(this).apply {
            val safe = PhotoWatermarkHelper.sanitizePrefix(savedPrefix)
            text = "Tên file: ${safe}_xxx_${stampPreview}.jpg"
            textSize = 11f
            setTextColor(Color.parseColor("#1565C0"))
            setPadding(0, 0, 0, 10)
        }
        container.addView(tvFilePreview)

        etPrefix.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val safe = PhotoWatermarkHelper.sanitizePrefix(s?.toString() ?: "")
                tvFilePreview.text = "Tên file: ${safe}_xxx_${stampPreview}.jpg"
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Location input (auto-fetched via Geocoder in background!)
        container.addView(TextView(this).apply {
            text = "Địa điểm in lên ảnh (tự động lấy hoặc gõ tay):"
            textSize = 12f
        })
        val fallbackLoc = SurveyStorage.loadLastManualLocation(this)
        val etLocation = EditText(this).apply {
            hint = "VD: Xã Hồng Thu, Huyện Sìn Hồ, Lai Châu"
            setText(fallbackLoc)
        }
        container.addView(etLocation)

        // Background reverse geocoding
        bgExecutor.execute {
            val resolved = PhotoWatermarkHelper.resolveAddressSync(this, coord.lat, coord.lon)
            if (resolved.isNotBlank()) {
                runOnUiThread {
                    if (etLocation.text.toString().trim() == fallbackLoc) {
                        etLocation.setText(resolved)
                    }
                }
            }
        }

        // Note input
        container.addView(TextView(this).apply {
            text = "Ghi chú in lên ảnh:"
            textSize = 12f
            setPadding(0, 8, 0, 0)
        })
        val etNote = EditText(this).apply {
            hint = "VD: Sạt lở taluy dương, đất đá C3..."
            setText(initialNote)
            minLines = 2
        }
        container.addView(etNote)

        val cbSavePoint = CheckBox(this).apply {
            text = "Tự động chấm thành điểm mốc trên bản đồ"
            isChecked = autoCreatePointDefault
            visibility = if (autoCreatePointDefault) View.VISIBLE else View.GONE
        }
        container.addView(cbSavePoint)

        AlertDialog.Builder(this)
            .setTitle("Đóng dấu & Lưu ảnh hiện trường")
            .setView(ScrollView(this).apply { addView(container) })
            .setCancelable(false)
            .setPositiveButton("Đóng dấu & Lưu") { _, _ ->
                val rawPrefix = etPrefix.text.toString().trim().ifBlank { "KhaoSat" }
                val locText = etLocation.text.toString().trim()
                val noteText = etNote.text.toString().trim()
                val safePrefix = PhotoWatermarkHelper.sanitizePrefix(rawPrefix)

                SurveyStorage.savePhotoPrefix(this, rawPrefix)
                if (locText.isNotBlank()) SurveyStorage.saveLastManualLocation(this, locText)
                val seq = SurveyStorage.nextPhotoSequence(this, safePrefix)

                val meta = WatermarkMeta(
                    prefix = rawPrefix,
                    timestamp = captureTime,
                    lat = coord.lat,
                    lon = coord.lon,
                    alt = coord.alt,
                    accuracy = coord.acc,
                    locationName = locText,
                    note = noteText
                )

                Toast.makeText(this, "Đang đóng dấu tọa độ lên ảnh...", Toast.LENGTH_SHORT).show()
                bgExecutor.execute {
                    try {
                        val res = PhotoWatermarkHelper.applyWatermarkAndSave(this, rawFile, meta, vnParams, seq)
                        val ptName = "${safePrefix}_${String.format(Locale.US, "%03d", seq)}"
                        runOnUiThread {
                            onSaved(res.appFilePath, res.fileName, locText, noteText, cbSavePoint.isChecked, ptName)
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "Lỗi đóng dấu ảnh: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .setNegativeButton("Hủy bỏ") { _, _ ->
                if (rawFile.exists()) rawFile.delete()
            }
            .show()
    }

    private fun launchRawCamera(onRawCaptured: (File) -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 201)
            Toast.makeText(this, "Vui lòng cấp quyền Camera rồi bấm chụp lại.", Toast.LENGTH_SHORT).show()
            return
        }
        val tmpDir = File(cacheDir, "raw_photos").apply { if (!exists()) mkdirs() }
        val tmpFile = File(tmpDir, "RAW_${System.currentTimeMillis()}.jpg")
        pendingRawPhotoFile = tmpFile
        pendingRawPhotoCallback = onRawCaptured
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tmpFile)
        takePictureLauncher.launch(uri)
    }

    // ==================== PERMISSIONS & LOCATION ====================
    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (!hasLocationPermission()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        } else {
            startUiLocationUpdates()
            enableMyLocationOverlay()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startUiLocationUpdates() {
        if (!hasLocationPermission()) return
        stopUiLocationUpdates()
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        uiLocationCallback = object : LocationCallback() {
            override fun onLocationResult(res: LocationResult) {
                val loc = res.lastLocation ?: return
                lastLocation = loc
                if (!hasCenteredOnGps) {
                    hasCenteredOnGps = true
                    binding.mapView.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
                    binding.mapView.controller.setZoom(17.5)
                }
                updateHud()
            }
        }
        fusedClient.requestLocationUpdates(req, uiLocationCallback!!, Looper.getMainLooper())
    }

    private fun stopUiLocationUpdates() {
        uiLocationCallback?.let {
            fusedClient.removeLocationUpdates(it)
            uiLocationCallback = null
        }
    }

    // ==================== HUD & OVERLAYS ====================
    private fun updateZoneHeader() {
        binding.tvZoneInfo.text = "VN-2000 | ${vnParams.zoneName}"
    }

    private fun updateHud() {
        val lat: Double
        val lon: Double
        val alt: Double
        val accText: String

        if (useCrosshairCoord) {
            val center = binding.mapView.mapCenter
            lat = center.latitude
            lon = center.longitude
            alt = 0.0
            accText = "Tâm chữ thập (+)"
        } else {
            val loc = lastLocation
            if (loc == null) {
                binding.tvVn2000XY.text = "X: ---.---   Y: ---.---"
                binding.tvWgsAndAlt.text = "Đang bắt tín hiệu vệ tinh GPS..."
                return
            }
            lat = loc.latitude
            lon = loc.longitude
            alt = loc.altitude
            accText = String.format(Locale.US, "H: %.1fm | ±%.1fm", alt, loc.accuracy)
        }

        val vn = Vn2000Projection.wgs84ToVn2000(lat, lon, alt, vnParams)
        binding.tvVn2000XY.text = String.format(Locale.US, "X: %.3f   Y: %.3f", vn.xNorthing, vn.yEasting)
        binding.tvWgsAndAlt.text = String.format(Locale.US, "%s | %.6f°, %.6f°", accText, lat, lon)
    }

    private fun redrawAllOverlays() {
        val map = binding.mapView
        for (ov in dataOverlays) {
            map.overlays.remove(ov)
        }
        dataOverlays.clear()

        // 1. Imported reference layers (Cyan / Blue)
        for (layer in importedLayers) {
            for (polyPts in layer.polygons) {
                val poly = Polygon(map).apply {
                    points = polyPts.map { GeoPoint(it.lat, it.lon) }
                    fillPaint.color = Color.argb(55, 0, 176, 255)
                    outlinePaint.color = Color.parseColor("#00E5FF")
                    outlinePaint.strokeWidth = 4f
                    title = layer.name
                }
                map.overlays.add(poly)
                dataOverlays.add(poly)
            }
            for (linePts in layer.lines) {
                val pl = Polyline(map).apply {
                    setPoints(linePts.map { GeoPoint(it.lat, it.lon) })
                    outlinePaint.color = Color.parseColor("#00E5FF")
                    outlinePaint.strokeWidth = 5f
                    title = layer.name
                }
                map.overlays.add(pl)
                dataOverlays.add(pl)
            }
            val blueIcon = ContextCompat.getDrawable(this, R.drawable.ic_pin_blue)
            for (pt in layer.points) {
                val m = Marker(map).apply {
                    position = GeoPoint(pt.lat, pt.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = blueIcon
                    title = "${pt.name} (${layer.name})"
                    setOnMarkerClickListener { _, _ ->
                        showPointDetailDialog(pt, isImported = true)
                        true
                    }
                }
                map.overlays.add(m)
                dataOverlays.add(m)
            }
        }

        // 2. Saved tracks & polygons (Green)
        for (trk in surveyTracks) {
            val gpts = trk.points.map { GeoPoint(it.lat, it.lon) }
            if (gpts.size < 2) continue
            if (trk.isPolygon && gpts.size >= 3) {
                val poly = Polygon(map).apply {
                    points = gpts
                    fillPaint.color = Color.argb(65, 76, 175, 80)
                    outlinePaint.color = Color.parseColor("#76FF03")
                    outlinePaint.strokeWidth = 5f
                    title = trk.name
                }
                map.overlays.add(poly)
                dataOverlays.add(poly)
            } else {
                val pl = Polyline(map).apply {
                    setPoints(gpts)
                    outlinePaint.color = Color.parseColor("#76FF03")
                    outlinePaint.strokeWidth = 6f
                    title = trk.name
                }
                map.overlays.add(pl)
                dataOverlays.add(pl)
            }
        }

        // 3. Saved waypoints (Red Pins)
        val redIcon = ContextCompat.getDrawable(this, R.drawable.ic_pin_red)
        for (pt in surveyPoints) {
            val m = Marker(map).apply {
                position = GeoPoint(pt.lat, pt.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = redIcon
                title = pt.name
                setOnMarkerClickListener { _, _ ->
                    showPointDetailDialog(pt, isImported = false)
                    true
                }
            }
            map.overlays.add(m)
            dataOverlays.add(m)
        }

        // 4. Measure overlay (Orange)
        if (isMeasureMode && measurePoints.isNotEmpty()) {
            if (measurePoints.size >= 3) {
                val poly = Polygon(map).apply {
                    points = measurePoints.toList()
                    fillPaint.color = Color.argb(60, 255, 111, 0)
                    outlinePaint.color = Color.parseColor("#FF9100")
                    outlinePaint.strokeWidth = 5f
                }
                map.overlays.add(poly)
                dataOverlays.add(poly)
            } else if (measurePoints.size == 2) {
                val pl = Polyline(map).apply {
                    setPoints(measurePoints.toList())
                    outlinePaint.color = Color.parseColor("#FF9100")
                    outlinePaint.strokeWidth = 6f
                }
                map.overlays.add(pl)
                dataOverlays.add(pl)
            }
            val orangeDot = ContextCompat.getDrawable(this, R.drawable.ic_pin_orange)
            for ((idx, gp) in measurePoints.withIndex()) {
                val m = Marker(map).apply {
                    position = gp
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = orangeDot
                    title = "Đỉnh ${idx + 1}"
                }
                map.overlays.add(m)
                dataOverlays.add(m)
            }
        }

        map.invalidate()
    }

    // ==================== TRACKING ====================
    private fun handleTrackingButtonClick() {
        if (!hasLocationPermission()) {
            requestPermissionsIfNeeded()
            return
        }
        if (TrackingState.isRecording) {
            Toast.makeText(this, "Đang chạy Tracking! Dùng thanh đỏ phía trên để Tạm dừng hoặc Lưu.", Toast.LENGTH_SHORT).show()
            return
        }
        sendTrackingCommand(TrackingService.ACTION_START)
        Toast.makeText(this, "Bắt đầu Tracking chạy ngầm (tắt màn hình vẫn tự vẽ tuyến)!", Toast.LENGTH_LONG).show()
    }

    private fun sendTrackingCommand(action: String) {
        val intent = Intent(this, TrackingService::class.java).apply { this.action = action }
        if (action == TrackingService.ACTION_START) {
            ContextCompat.startForegroundService(this, intent)
        } else {
            startService(intent)
        }
    }

    private fun updateTrackingUi() {
        if (TrackingState.isRecording) {
            binding.trackingBanner.visibility = View.VISIBLE
            val dist = TrackingState.totalDistanceMeters
            val distStr = if (dist >= 1000.0) String.format(Locale.US, "%.3f km", dist / 1000.0)
            else String.format(Locale.US, "%.1f m", dist)
            val prefix = if (TrackingState.isPaused) "⏸ TẠM DỪNG" else "● ĐANG TRACKING"
            binding.tvTrackingStatus.text = "$prefix: $distStr • ${TrackingState.points.size} đỉnh"
            binding.btnPauseTrack.text = if (TrackingState.isPaused) "Tiếp tục" else "Tạm dừng"
            binding.tvTrackBtnLabel.text = "Đang ghi..."
            binding.tvTrackBtnLabel.setTextColor(Color.parseColor("#FF5252"))
            liveTrackPolyline?.setPoints(TrackingState.points.map { GeoPoint(it.lat, it.lon) })
            binding.mapView.invalidate()
        } else {
            binding.trackingBanner.visibility = View.GONE
            binding.tvTrackBtnLabel.text = "Tracking"
            binding.tvTrackBtnLabel.setTextColor(Color.WHITE)
            liveTrackPolyline?.setPoints(emptyList())
            binding.mapView.invalidate()
        }
    }

    private fun showSaveTrackDialog() {
        val pts = TrackingState.points.toList()
        if (pts.size < 2) {
            Toast.makeText(this, "Cần ít nhất 2 điểm để lưu tuyến!", Toast.LENGTH_SHORT).show()
            return
        }
        val defaultName = "Tuyen_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val input = EditText(this).apply { setText(defaultName) }
        val cbPoly = CheckBox(this).apply { text = "Khép kín thành vùng (Polygon)" }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
            addView(input)
            addView(cbPoly)
        }
        AlertDialog.Builder(this)
            .setTitle("Lưu tuyến Tracking (${pts.size} đỉnh)")
            .setView(layout)
            .setPositiveButton("Lưu") { _, _ ->
                val name = input.text.toString().trim().ifBlank { defaultName }
                surveyTracks.add(SurveyTrack(name = name, points = pts, isPolygon = cbPoly.isChecked))
                SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                sendTrackingCommand(TrackingService.ACTION_STOP)
                TrackingState.clear()
                redrawAllOverlays()
                updateTrackingUi()
                Toast.makeText(this, "Đã lưu tuyến: $name", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Quay lại", null)
            .show()
    }

    // ==================== WAYPOINT + WATERMARKED PHOTO ====================
    private fun showAddWaypointDialog() {
        val coord = getCurrentCaptureCoord()
        val vn = Vn2000Projection.wgs84ToVn2000(coord.lat, coord.lon, coord.alt, vnParams)
        val defaultName = "D${surveyPoints.size + 1}"
        val sourceLabel = if (coord.isCrosshair) "Tọa độ tâm chữ thập (+)"
        else String.format(Locale.US, "Tọa độ GPS (sai số ±%.1fm)", coord.acc)

        val tvCoord = TextView(this).apply {
            text = String.format(
                Locale.US,
                "%s\nX (Bắc): %.3f\nY (Đông): %.3f\nH: %.1f m",
                sourceLabel, vn.xNorthing, vn.yEasting, coord.alt
            )
            setPadding(0, 0, 0, 12)
        }
        val etName = EditText(this).apply {
            hint = "Tên điểm (VD: D1, Coc_Km1...)"
            setText(defaultName)
        }
        val etLoc = EditText(this).apply {
            hint = "Địa điểm (VD: Bản Giang, Tam Đường...)"
            setText(SurveyStorage.loadLastManualLocation(this@MainActivity))
        }
        val etNote = EditText(this).apply {
            hint = "Ghi chú hiện trạng (VD: Cống hộp, đất đá C3...)"
        }

        // Background Geocoder fill for Waypoint dialog too
        bgExecutor.execute {
            val resolved = PhotoWatermarkHelper.resolveAddressSync(this, coord.lat, coord.lon)
            if (resolved.isNotBlank()) {
                runOnUiThread {
                    if (etLoc.text.toString().trim() == SurveyStorage.loadLastManualLocation(this@MainActivity)) {
                        etLoc.setText(resolved)
                    }
                }
            }
        }

        var capturedPhotoPath = ""
        val tvPhotoStatus = TextView(this).apply {
            text = "Ảnh thực địa: Chưa chụp"
            setPadding(0, 12, 0, 6)
        }
        val btnPhoto = Button(this).apply {
            text = "📷 Chụp ảnh đóng dấu tọa độ"
            setOnClickListener {
                val capTime = System.currentTimeMillis()
                launchRawCamera { rawFile ->
                    showWatermarkConfirmDialog(
                        rawFile = rawFile,
                        coord = coord,
                        captureTime = capTime,
                        initialNote = etNote.text.toString().trim(),
                        autoCreatePointDefault = false,
                        onSaved = { savedPath, fileName, locText, note, _, _ ->
                            capturedPhotoPath = savedPath
                            if (locText.isNotBlank()) etLoc.setText(locText)
                            if (note.isNotBlank()) etNote.setText(note)
                            tvPhotoStatus.text = "Ảnh đã đóng dấu: $fileName"
                        }
                    )
                }
            }
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 20, 44, 12)
            addView(tvCoord)
            addView(etName)
            addView(etLoc)
            addView(etNote)
            addView(tvPhotoStatus)
            addView(btnPhoto)
        }

        AlertDialog.Builder(this)
            .setTitle("Chấm điểm khảo sát")
            .setView(ScrollView(this).apply { addView(layout) })
            .setPositiveButton("Lưu điểm") { _, _ ->
                val name = etName.text.toString().trim().ifBlank { defaultName }
                val locText = etLoc.text.toString().trim()
                if (locText.isNotBlank()) SurveyStorage.saveLastManualLocation(this, locText)
                surveyPoints.add(
                    SurveyPoint(
                        name = name,
                        lat = coord.lat,
                        lon = coord.lon,
                        alt = coord.alt,
                        accuracy = coord.acc,
                        locationText = locText,
                        note = etNote.text.toString().trim(),
                        photoPath = capturedPhotoPath
                    )
                )
                SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                redrawAllOverlays()
                Toast.makeText(this, "Đã lưu điểm $name", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showPointDetailDialog(pt: SurveyPoint, isImported: Boolean) {
        val vn = Vn2000Projection.wgs84ToVn2000(pt.lat, pt.lon, pt.alt, vnParams)
        val info = StringBuilder()
        info.append("Hệ: ${vnParams.zoneName}\n")
        info.append(String.format(Locale.US, "X (Bắc): %.3f m\n", vn.xNorthing))
        info.append(String.format(Locale.US, "Y (Đông): %.3f m\n", vn.yEasting))
        info.append(String.format(Locale.US, "H (Cao độ): %.2f m\n", pt.alt))
        info.append(String.format(Locale.US, "WGS84: %.6f, %.6f\n", pt.lat, pt.lon))
        if (pt.locationText.isNotBlank()) info.append("Địa điểm: ${pt.locationText}\n")
        if (pt.note.isNotBlank()) info.append("Ghi chú: ${pt.note}\n")
        if (pt.photoPath.isNotBlank()) info.append("File ảnh: ${File(pt.photoPath).name}\n")

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 20, 44, 12)
            addView(TextView(this@MainActivity).apply { text = info.toString() })
        }

        if (pt.photoPath.isNotBlank()) {
            val f = File(pt.photoPath)
            if (f.exists()) {
                val bmp = BitmapFactory.decodeFile(f.absolutePath)
                if (bmp != null) {
                    val iv = ImageView(this).apply {
                        setImageBitmap(bmp)
                        adjustViewBounds = true
                        maxHeight = 650
                    }
                    layout.addView(iv)
                }
            }
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(pt.name)
            .setView(ScrollView(this).apply { addView(layout) })
            .setPositiveButton("Đóng", null)

        if (pt.photoPath.isNotBlank() && File(pt.photoPath).exists()) {
            builder.setNeutralButton("Gửi ảnh") { _, _ ->
                try {
                    val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", File(pt.photoPath))
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Gửi ảnh hiện trường"))
                } catch (e: Exception) {
                    Toast.makeText(this, "Không chia sẻ được ảnh: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        if (!isImported) {
            builder.setNegativeButton("Xóa điểm") { _, _ ->
                surveyPoints.removeAll { it.id == pt.id }
                SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                redrawAllOverlays()
            }
        }
        builder.show()
    }

    // ==================== MEASURE MODE ====================
    private fun toggleMeasureMode() {
        isMeasureMode = !isMeasureMode
        if (isMeasureMode) {
            measurePoints.clear()
            binding.measureBanner.visibility = View.VISIBLE
            updateMeasureBanner()
            Toast.makeText(this, "Chạm trực tiếp lên bản đồ hoặc bấm '+ Tâm' để đo dài & diện tích.", Toast.LENGTH_SHORT).show()
        } else {
            measurePoints.clear()
            binding.measureBanner.visibility = View.GONE
            redrawAllOverlays()
        }
    }

    private fun updateMeasureBanner() {
        val wgs = measurePoints.map { Wgs84Coord(it.latitude, it.longitude, 0.0) }
        val len = Vn2000Projection.polylineLengthVn2000(wgs, vnParams)
        val area = Vn2000Projection.polygonAreaVn2000(wgs, vnParams)
        val lenStr = if (len >= 1000.0) String.format(Locale.US, "%.3f km", len / 1000.0) else String.format(Locale.US, "%.2f m", len)
        val areaStr = if (measurePoints.size >= 3) {
            String.format(Locale.US, " | DT: %.1f m² (%.4f ha)", area, area / 10000.0)
        } else ""
        binding.tvMeasureInfo.text = "ĐO (${measurePoints.size} đỉnh): Dài $lenStr$areaStr"
    }

    private fun showSaveMeasureDialog() {
        if (measurePoints.size < 2) {
            Toast.makeText(this, "Cần chấm ít nhất 2 đỉnh để lưu!", Toast.LENGTH_SHORT).show()
            return
        }
        val defaultName = "DoDac_" + SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val et = EditText(this).apply { setText(defaultName) }
        val cbPoly = CheckBox(this).apply {
            text = "Lưu dạng Vùng khép kín (Polygon)"
            isChecked = measurePoints.size >= 3
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
            addView(et)
            addView(cbPoly)
        }
        AlertDialog.Builder(this)
            .setTitle("Lưu kết quả đo đạc")
            .setView(box)
            .setPositiveButton("Lưu") { _, _ ->
                val tps = measurePoints.map { TrackPoint(it.latitude, it.longitude, 0.0, 0f, System.currentTimeMillis()) }
                surveyTracks.add(SurveyTrack(name = et.text.toString().trim().ifBlank { defaultName }, points = tps, isPolygon = cbPoly.isChecked))
                SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                isMeasureMode = false
                measurePoints.clear()
                binding.measureBanner.visibility = View.GONE
                redrawAllOverlays()
                Toast.makeText(this, "Đã lưu vào dữ liệu dự án!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    // ==================== MAP LAYERS & OFFLINE DOWNLOAD ====================
    private fun showMapLayerDialog() {
        AlertDialog.Builder(this)
            .setTitle("Chọn nền bản đồ 2D")
            .setSingleChoiceItems(CustomTileSources.NAMES, currentMapType) { dialog, which ->
                currentMapType = which
                SurveyStorage.saveMapType(this, which)
                binding.mapView.setTileSource(CustomTileSources.byIndex(which))
                dialog.dismiss()
            }
            .setNeutralButton("Cài đặt lớp Đồng mức...") { _, _ ->
                showContourOptionsDialog()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showOfflineDownloadDialog() {
        val map = binding.mapView
        val bbox: BoundingBox = map.boundingBox
        val curZoom = map.zoomLevelDouble.toInt().coerceIn(10, 18)
        val maxZoom = (curZoom + 2).coerceAtMost(18)
        val cm = CacheManager(map)
        val count = cm.possibleTilesInArea(bbox, curZoom, maxZoom)

        if (count > 1800) {
            AlertDialog.Builder(this)
                .setTitle("Vùng chọn quá rộng ($count ô ảnh)")
                .setMessage("Vui lòng phóng to (zoom gần hơn) vào đúng khu vực tuyến khảo sát rồi bấm tải lại để tránh đầy bộ nhớ (giới hạn mỗi lần < 1800 ô).")
                .setPositiveButton("Đã hiểu", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Tải vùng bản đồ Offline")
            .setMessage("Tải vùng đang hiển thị trên màn hình (mức zoom $curZoom đến $maxZoom, khoảng $count ô ảnh) vào bộ nhớ máy để xem khi mất sóng?")
            .setPositiveButton("Tải ngay") { _, _ ->
                startOfflineDownload(cm, bbox, curZoom, maxZoom)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun startOfflineDownload(cm: CacheManager, bbox: BoundingBox, zMin: Int, zMax: Int) {
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
        }
        val tv = TextView(this).apply { text = "Đang chuẩn bị tải ảnh bản đồ..." }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
            addView(tv)
            addView(progressBar)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("Đang tải bản đồ Offline")
            .setView(box)
            .setCancelable(false)
            .create()
        dlg.show()

        var totalTiles = 1
        cm.downloadAreaAsync(this, bbox, zMin, zMax, object : CacheManager.CacheManagerCallback {
            override fun downloadStarted() {
                runOnUiThread { tv.text = "Đang tải dữ liệu..." }
            }

            override fun setPossibleTilesInArea(total: Int) {
                totalTiles = maxOf(1, total)
                runOnUiThread { progressBar.max = totalTiles }
            }

            override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {
                runOnUiThread {
                    progressBar.progress = progress
                    tv.text = "Đã tải $progress / $totalTiles ô (Zoom $currentZoomLevel)"
                }
            }

            override fun onTaskComplete() {
                runOnUiThread {
                    dlg.dismiss()
                    Toast.makeText(this@MainActivity, "Tải xong bản đồ Offline! Có thể tắt mạng dùng ngoài thực địa.", Toast.LENGTH_LONG).show()
                }
            }

            override fun onTaskFailed(errors: Int) {
                runOnUiThread {
                    dlg.dismiss()
                    Toast.makeText(this@MainActivity, "Hoàn tất (có $errors ô lỗi mạng).", Toast.LENGTH_LONG).show()
                }
            }
        })
    }

    // ==================== IMPORT / EXPORT ====================
    private fun showImportExportDialog() {
        val options = arrayOf(
            "📥 Nhập file lên bản đồ (KML / KMZ / DXF / CSV)",
            "📤 Xuất AutoCAD (.DXF - Hệ VN-2000)",
            "📤 Xuất Google Earth (.KMZ - Kèm ảnh đã đóng dấu)",
            "📤 Xuất Google Earth (.KML)",
            "📤 Xuất bảng tọa độ Excel (.CSV - VN-2000 & WGS84)",
            "🔗 Chia sẻ nhanh qua Zalo / Gmail (DXF / KMZ / CSV)"
        )
        AlertDialog.Builder(this)
            .setTitle("Nhập / Xuất dữ liệu khảo sát")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> importFileLauncher.launch(arrayOf("*/*"))
                    1 -> triggerSaveExport("DXF")
                    2 -> triggerSaveExport("KMZ")
                    3 -> triggerSaveExport("KML")
                    4 -> triggerSaveExport("CSV")
                    5 -> showQuickShareDialog()
                }
            }
            .show()
    }

    private fun triggerSaveExport(format: String) {
        if (surveyPoints.isEmpty() && surveyTracks.isEmpty()) {
            Toast.makeText(this, "Chưa có điểm hoặc tuyến nào để xuất!", Toast.LENGTH_SHORT).show()
            return
        }
        pendingExportFormat = format
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val ext = format.lowercase(Locale.US)
        exportFileLauncher.launch("VN2000_KhaoSat_${stamp}.$ext")
    }

    private fun handleExportToUri(uri: Uri, format: String) {
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                when (format) {
                    "DXF" -> out.write(FormatHandlers.exportDxf(surveyPoints, surveyTracks, vnParams).toByteArray(Charsets.UTF_8))
                    "KML" -> out.write(FormatHandlers.exportKml(surveyPoints, surveyTracks, vnParams, false).toByteArray(Charsets.UTF_8))
                    "KMZ" -> FormatHandlers.exportKmz(out, surveyPoints, surveyTracks, vnParams)
                    "CSV" -> out.write(FormatHandlers.exportCsv(surveyPoints, surveyTracks, vnParams))
                }
            }
            Toast.makeText(this, "Đã xuất file $format thành công!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi xuất file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showQuickShareDialog() {
        if (surveyPoints.isEmpty() && surveyTracks.isEmpty()) {
            Toast.makeText(this, "Chưa có điểm hoặc tuyến nào để chia sẻ!", Toast.LENGTH_SHORT).show()
            return
        }
        val formats = arrayOf("AutoCAD (.DXF)", "Google Earth kèm ảnh (.KMZ)", "Google Earth (.KML)", "Bảng tọa độ Excel (.CSV)")
        AlertDialog.Builder(this)
            .setTitle("Chọn định dạng gửi Zalo / Gmail")
            .setItems(formats) { _, idx ->
                val ext = listOf("dxf", "kmz", "kml", "csv")[idx]
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val exportDir = File(cacheDir, "exports").apply { mkdirs() }
                val file = File(exportDir, "VN2000_KhaoSat_${stamp}.$ext")
                try {
                    file.outputStream().use { out ->
                        when (ext) {
                            "dxf" -> out.write(FormatHandlers.exportDxf(surveyPoints, surveyTracks, vnParams).toByteArray(Charsets.UTF_8))
                            "kml" -> out.write(FormatHandlers.exportKml(surveyPoints, surveyTracks, vnParams, false).toByteArray(Charsets.UTF_8))
                            "kmz" -> FormatHandlers.exportKmz(out, surveyPoints, surveyTracks, vnParams)
                            "csv" -> out.write(FormatHandlers.exportCsv(surveyPoints, surveyTracks, vnParams))
                        }
                    }
                    val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "*/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Gửi file khảo sát"))
                } catch (e: Exception) {
                    Toast.makeText(this, "Lỗi tạo file chia sẻ: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun handleImportUri(uri: Uri) {
        val fileName = getFileNameFromUri(uri) ?: "File_Nhap"
        val lower = fileName.lowercase(Locale.US)
        try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val layer = when {
                    lower.endsWith(".kmz") -> FormatHandlers.importKmz(stream, fileName)
                    lower.endsWith(".kml") -> FormatHandlers.importKml(stream, fileName)
                    lower.endsWith(".dxf") -> FormatHandlers.importDxf(stream, vnParams, fileName)
                    lower.endsWith(".csv") || lower.endsWith(".txt") -> FormatHandlers.importCsv(stream, vnParams, fileName)
                    else -> {
                        Toast.makeText(this, "Định dạng không hỗ trợ! Hãy chọn file .kml, .kmz, .dxf hoặc .csv", Toast.LENGTH_LONG).show()
                        return
                    }
                }
                val totalObjs = layer.points.size + layer.lines.size + layer.polygons.size
                if (totalObjs == 0) {
                    Toast.makeText(this, "Không đọc được tọa độ hợp lệ trong $fileName (kiểm tra lại kinh tuyến trục VN-2000 hoặc định dạng).", Toast.LENGTH_LONG).show()
                    return
                }
                importedLayers.add(layer)
                redrawAllOverlays()
                zoomToImportedLayer(layer)
                Toast.makeText(
                    this,
                    "Đã nạp $fileName: ${layer.points.size} điểm, ${layer.lines.size} tuyến, ${layer.polygons.size} vùng.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi đọc file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun zoomToImportedLayer(layer: ImportedLayer) {
        val allPts = mutableListOf<GeoPoint>()
        layer.points.forEach { allPts.add(GeoPoint(it.lat, it.lon)) }
        layer.lines.flatten().forEach { allPts.add(GeoPoint(it.lat, it.lon)) }
        layer.polygons.flatten().forEach { allPts.add(GeoPoint(it.lat, it.lon)) }
        if (allPts.isEmpty()) return
        if (allPts.size == 1) {
            binding.mapView.controller.animateTo(allPts[0])
            binding.mapView.controller.setZoom(17.5)
        } else {
            val box = BoundingBox.fromGeoPointsSafe(allPts)
            binding.mapView.zoomToBoundingBox(box, true, 80)
        }
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
        }
        return name ?: uri.lastPathSegment
    }

    // ==================== DATA MANAGER ====================
    private fun showDataListDialog() {
        val items = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        for (pt in surveyPoints) {
            val vn = Vn2000Projection.wgs84ToVn2000(pt.lat, pt.lon, pt.alt, vnParams)
            val camTag = if (pt.photoPath.isNotBlank()) "📷 " else ""
            items.add("📍 $camTag${pt.name} (X:${String.format(Locale.US, "%.1f", vn.xNorthing)}, Y:${String.format(Locale.US, "%.1f", vn.yEasting)})")
            actions.add {
                binding.mapView.controller.animateTo(GeoPoint(pt.lat, pt.lon))
                binding.mapView.controller.setZoom(18.5)
                showPointDetailDialog(pt, isImported = false)
            }
        }
        for (trk in surveyTracks) {
            val len = Vn2000Projection.polylineLengthVn2000(trk.points.map { Wgs84Coord(it.lat, it.lon, it.alt) }, vnParams)
            val icon = if (trk.isPolygon) "⬟" else "〰️"
            items.add("$icon ${trk.name} (${String.format(Locale.US, "%.1f", len)} m • ${trk.points.size} đỉnh)")
            actions.add {
                val gpts = trk.points.map { GeoPoint(it.lat, it.lon) }
                if (gpts.isNotEmpty()) {
                    binding.mapView.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(gpts), true, 80)
                }
                showTrackOptionsDialog(trk)
            }
        }
        for (imp in importedLayers) {
            items.add("📂 [Nạp ngoài] ${imp.name}")
            actions.add { zoomToImportedLayer(imp) }
        }

        if (items.isEmpty()) {
            Toast.makeText(this, "Chưa có dữ liệu nào được lưu.", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Dữ liệu (${surveyPoints.size} điểm, ${surveyTracks.size} tuyến)")
            .setItems(items.toTypedArray()) { _, which -> actions[which]() }
            .setNeutralButton("Xóa lớp nạp ngoài") { _, _ ->
                importedLayers.clear()
                redrawAllOverlays()
                Toast.makeText(this, "Đã ẩn toàn bộ lớp file nạp ngoài.", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun showTrackOptionsDialog(trk: SurveyTrack) {
        val wgs = trk.points.map { Wgs84Coord(it.lat, it.lon, it.alt) }
        val len = Vn2000Projection.polylineLengthVn2000(wgs, vnParams)
        val area = if (trk.isPolygon) Vn2000Projection.polygonAreaVn2000(wgs, vnParams) else 0.0
        val msg = StringBuilder()
        msg.append("Số đỉnh: ${trk.points.size}\n")
        msg.append(String.format(Locale.US, "Chiều dài VN-2000: %.2f m\n", len))
        if (trk.isPolygon) {
            msg.append(String.format(Locale.US, "Diện tích VN-2000: %.2f m² (%.4f ha)\n", area, area / 10000.0))
        }
        AlertDialog.Builder(this)
            .setTitle(trk.name)
            .setMessage(msg.toString())
            .setNegativeButton("Xóa tuyến") { _, _ ->
                surveyTracks.removeAll { it.id == trk.id }
                SurveyStorage.saveData(this, surveyPoints, surveyTracks)
                redrawAllOverlays()
            }
            .setPositiveButton("Đóng", null)
            .show()
    }

    // ==================== SETTINGS ====================
    private fun showSettingsDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 16)
        }

        fun addLabel(t: String) {
            container.addView(TextView(this).apply {
                text = t
                textSize = 13f
                setPadding(0, 14, 0, 4)
            })
        }

        fun addNumInput(value: String): EditText {
            return EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                setText(value)
                container.addView(this)
            }
        }

        addLabel("Tỉnh / Kinh tuyến trục VN-2000:")
        val zoneNames = Vn2000Projection.ZONES.map { it.name }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, zoneNames)
            val idx = Vn2000Projection.ZONES.indexOfFirst { it.name == vnParams.zoneName }.coerceAtLeast(0)
            setSelection(idx)
        }
        container.addView(spinner)

        val cbCadSwap = CheckBox(this).apply {
            text = "Chuẩn AutoCAD VN (DXF: X_CAD = Y_Đông, Y_CAD = X_Bắc)"
            isChecked = vnParams.cadSwapXY
        }
        container.addView(cbCadSwap)

        addLabel("Tiền tố tên file ảnh chụp mặc định:")
        val etDefaultPrefix = EditText(this).apply {
            setText(SurveyStorage.loadPhotoPrefix(this@MainActivity))
            hint = "VD: Km3_SatLo, KhaoSat..."
        }
        container.addView(etDefaultPrefix)

        addLabel("Cài đặt Tracking chạy ngầm:")
        addLabel("Khoảng cách tối thiểu giữa 2 đỉnh (mét):")
        val etMinDist = addNumInput(trackingConfig.minDistanceMeters.toString())
        addLabel("Chu kỳ đọc GPS (giây):")
        val etMinSec = addNumInput((trackingConfig.minTimeMs / 1000.0).toString())
        addLabel("Lọc bỏ điểm GPS sai số lớn hơn (mét):")
        val etMaxAcc = addNumInput(trackingConfig.maxAccuracyMeters.toString())

        addLabel("7 Tham số chuyển đổi VN-2000 → WGS84 (QĐ 05/2007):")
        val etDx = addNumInput(vnParams.dx.toString()).apply { hint = "dX" }
        val etDy = addNumInput(vnParams.dy.toString()).apply { hint = "dY" }
        val etDz = addNumInput(vnParams.dz.toString()).apply { hint = "dZ" }
        val etRx = addNumInput(vnParams.rxArcSec.toString()).apply { hint = "rX (giây)" }
        val etRy = addNumInput(vnParams.ryArcSec.toString()).apply { hint = "rY (giây)" }
        val etRz = addNumInput(vnParams.rzArcSec.toString()).apply { hint = "rZ (giây)" }
        val etDs = addNumInput(vnParams.dsPpm.toString()).apply { hint = "dS (ppm)" }

        AlertDialog.Builder(this)
            .setTitle("Cài đặt VN-2000, Ảnh & Tracking")
            .setView(ScrollView(this).apply { addView(container) })
            .setPositiveButton("Lưu cài đặt") { _, _ ->
                val z = Vn2000Projection.ZONES[spinner.selectedItemPosition]
                vnParams = Vn2000Params(
                    zoneName = z.name,
                    centralMeridianDeg = z.centralMeridianDeg,
                    scaleFactor = z.scaleFactor,
                    dx = etDx.text.toString().toDoubleOrNull() ?: vnParams.dx,
                    dy = etDy.text.toString().toDoubleOrNull() ?: vnParams.dy,
                    dz = etDz.text.toString().toDoubleOrNull() ?: vnParams.dz,
                    rxArcSec = etRx.text.toString().toDoubleOrNull() ?: vnParams.rxArcSec,
                    ryArcSec = etRy.text.toString().toDoubleOrNull() ?: vnParams.ryArcSec,
                    rzArcSec = etRz.text.toString().toDoubleOrNull() ?: vnParams.rzArcSec,
                    dsPpm = etDs.text.toString().toDoubleOrNull() ?: vnParams.dsPpm,
                    cadSwapXY = cbCadSwap.isChecked
                )
                trackingConfig = TrackingConfig(
                    minDistanceMeters = etMinDist.text.toString().toFloatOrNull()?.coerceAtLeast(0.5f) ?: 3.0f,
                    minTimeMs = ((etMinSec.text.toString().toDoubleOrNull() ?: 2.0).coerceAtLeast(1.0) * 1000.0).toLong(),
                    maxAccuracyMeters = etMaxAcc.text.toString().toFloatOrNull()?.coerceAtLeast(5.0f) ?: 30.0f
                )
                val pref = etDefaultPrefix.text.toString().trim().ifBlank { "KhaoSat" }
                SurveyStorage.savePhotoPrefix(this, pref)
                SurveyStorage.saveParams(this, vnParams)
                SurveyStorage.saveTrackingConfig(this, trackingConfig)
                updateZoneHeader()
                updateHud()
                Toast.makeText(this, "Đã lưu cấu hình: ${vnParams.zoneName}", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Mặc định Lai Châu") { _, _ ->
                vnParams = Vn2000Params()
                trackingConfig = TrackingConfig()
                SurveyStorage.saveParams(this, vnParams)
                SurveyStorage.saveTrackingConfig(this, trackingConfig)
                updateZoneHeader()
                updateHud()
                Toast.makeText(this, "Đã khôi phục mặc định Lai Châu 103°00' (Múi 3°)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
}
