package com.tempusrevolve.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.ar.core.ArCoreApk
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(Screen.Map)
    private val testSites by lazy {
        if (BuildConfig.GEOSPATIAL_FIELD_TEST) loadHistoricalSites(assets, "field-test-sites.json") else emptyMap()
    }
    private val locations by lazy {
        val testLocation = testSites[LIBERTY_TEST_ID]?.let { loadLibertyTestLocation(assets, it) }
        listOfNotNull(testLocation) + loadNoviSadLocations(assets)
    }
    private val historicalSites by lazy { loadHistoricalSites(assets) + testSites }
    private var selectedLocation by mutableStateOf<HistoricLocation?>(null)
    private val selectedSite get() = selectedLocation?.id?.let(historicalSites::get)
    private val hasGeospatialConsent get() = getPreferences(MODE_PRIVATE).getBoolean("geospatialConsent", false)
    private var sceneAttempt by mutableIntStateOf(0)
    private var checkGeneration = 0
    private var readyForInstall = false
    private var resumed = false
    private var requestedInstall = false
    private var askedForCamera = false
    private var askedForLocation = false
    private val diagnostics by lazy { ArDiagnostics.get(applicationContext) }
    private var reportOpen by mutableStateOf(false)
    private var reportNote by mutableStateOf("")
    private var reportSaving by mutableStateOf(false)

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        diagnostics.record("camera_permission granted=$granted")
        if (screen == Screen.Camera && granted) checkArSupport()
    }

    private val locationPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val precise = hasPreciseLocation()
        diagnostics.record("historical_location_permission precise=$precise")
        if (screen == Screen.GeoPermission && precise) checkArSupport()
    }

    private val reportDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) {
            reportSaving = false
        } else {
            lifecycleScope.launch {
                try {
                    diagnostics.export(uri, reportNote)
                    reportNote = ""
                    reportOpen = false
                    Toast.makeText(this@MainActivity, R.string.report_saved, Toast.LENGTH_LONG).show()
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    Toast.makeText(this@MainActivity, R.string.report_save_failed, Toast.LENGTH_LONG).show()
                } finally {
                    reportSaving = false
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val locationId = savedInstanceState?.getString("locationId")
        selectedLocation = locations.firstOrNull { it.id == locationId }
        requestedInstall = savedInstanceState?.getBoolean("requestedInstall") == true &&
            selectedSite != null && BuildConfig.HAS_ARCORE_API_KEY && hasGeospatialConsent
        askedForCamera = savedInstanceState?.getBoolean("askedForCamera") == true
        askedForLocation = savedInstanceState?.getBoolean("askedForLocation") == true
        reportOpen = savedInstanceState?.getBoolean("reportOpen") == true
        reportNote = savedInstanceState?.getString("reportNote").orEmpty()
        diagnostics.record("app_started")
        screen = when {
            requestedInstall -> Screen.Installing
            selectedLocation?.reconstruction != null && savedInstanceState?.getBoolean("viewerOpen") == true -> Screen.Viewer
            selectedLocation != null -> Screen.Card
            else -> Screen.Map
        }
        enableEdgeToEdge()
        setContent {
            ArchiveTheme {
                val navigationState = rememberSaveableStateHolder()
                BackHandler(enabled = screen != Screen.Map) {
                    if (screen == Screen.Card) openMap() else openCard()
                }
                val lightSystemBars = screen in listOf(Screen.Map, Screen.Card, Screen.Viewer)
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = lightSystemBars
                        isAppearanceLightNavigationBars = lightSystemBars
                    }
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when (screen) {
                        Screen.Map -> navigationState.SaveableStateProvider("map") {
                            NoviSadMap(locations = locations, onOpenLocation = ::openLocation)
                        }
                        Screen.Card -> selectedLocation?.let { location ->
                            navigationState.SaveableStateProvider(location.id) {
                                LocationCard(
                                    location = location,
                                    site = historicalSites[location.id],
                                    onBack = ::openMap,
                                    onOpenAr = ::openRevolve,
                                    onOpenViewer = ::openViewer,
                                    onReport = ::openReport
                                )
                            }
                        }
                        Screen.Viewer -> selectedLocation?.let { location ->
                            location.reconstruction?.let { LocationViewer(location, it, ::openCard) }
                        }
                        Screen.Ar -> key(sceneAttempt) {
                            HistoricalArScene(
                                location = checkNotNull(selectedLocation),
                                site = checkNotNull(selectedSite),
                                onError = ::handleArError,
                                onInternetUnavailable = { if (screen == Screen.Ar) showArOffline() },
                                onRestart = {
                                    diagnostics.record("ar_restart_requested")
                                    sceneAttempt++
                                },
                                onBack = ::openCard,
                                onOpenViewer = ::openViewer,
                                diagnostics = diagnostics,
                                onReport = ::openReport
                            )
                        }
                        else -> selectedLocation?.let { location ->
                            val actions: (@Composable () -> Unit)? = when (screen) {
                                Screen.Camera -> ({
                                    ArchiveAction(stringResource(R.string.allow_camera), ::requestCamera, Modifier.fillMaxWidth())
                                })
                                Screen.GeoConsent -> ({
                                    TextButton(onClick = {
                                        openPolicy("https://support.google.com/ar?p=how-google-play-services-for-ar-handles-your-data")
                                    }) { Text(stringResource(R.string.geo_data_details)) }
                                    TextButton(onClick = { openPolicy("https://policies.google.com/privacy") }) {
                                        Text(stringResource(R.string.geo_privacy_policy))
                                    }
                                    ArchiveAction(stringResource(R.string.geo_continue), ::acceptGeospatialConsent, Modifier.fillMaxWidth())
                                })
                                Screen.GeoPermission -> ({
                                    ArchiveAction(stringResource(R.string.geo_allow_location), ::requestLocation, Modifier.fillMaxWidth())
                                })
                                Screen.ArOffline, Screen.CheckFailed, Screen.InstallFailed, Screen.CameraUnavailable,
                                Screen.NoCameraFrames, Screen.ArFailed -> ({
                                    ArchiveAction(stringResource(R.string.retry), ::retry, Modifier.fillMaxWidth())
                                })
                                else -> null
                            }
                            val preparing = screen == Screen.Checking || screen == Screen.Installing || screen == Screen.GeoConsent
                            Box(Modifier.fillMaxSize().background(ArchiveCamera)) {
                                RevolveChrome(
                                    location = location,
                                    title = stringResource(when {
                                        screen == Screen.ArOffline -> R.string.geo_offline_title
                                        preparing -> R.string.open_ar
                                        else -> R.string.revolve_unavailable_title
                                    }),
                                    instruction = stringResource(screen.message),
                                    onBack = ::openCard,
                                    onOpenViewer = ::openViewer,
                                    warning = !preparing,
                                    onReport = if (preparing) null else ::openReport,
                                    actions = actions
                                )
                            }
                        }
                    }
                }
                if (reportOpen) {
                    AlertDialog(
                        onDismissRequest = { if (!reportSaving) reportOpen = false },
                        title = { Text(stringResource(R.string.ar_report)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.report_description))
                                OutlinedTextField(
                                    value = reportNote,
                                    onValueChange = { reportNote = it.take(600) },
                                    label = { Text(stringResource(R.string.report_note)) },
                                    enabled = !reportSaving,
                                    maxLines = 4
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = ::saveReport, enabled = !reportSaving) {
                                Text(stringResource(R.string.report_save))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { reportOpen = false }, enabled = !reportSaving) {
                                Text(stringResource(R.string.report_close))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        when (screen) {
            Screen.Installing -> requestArInstall()
            Screen.Checking -> if (readyForInstall) requestArInstall()
            Screen.Camera -> if (hasCameraPermission()) checkArSupport()
            Screen.GeoPermission -> if (hasPreciseLocation()) checkArSupport()
            Screen.Ar -> permissionScreen()?.let { screen = it }
            else -> Unit
        }
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("locationId", selectedLocation?.id)
        outState.putBoolean("viewerOpen", screen == Screen.Viewer)
        outState.putBoolean("requestedInstall", requestedInstall)
        outState.putBoolean("askedForCamera", askedForCamera)
        outState.putBoolean("askedForLocation", askedForLocation)
        outState.putBoolean("reportOpen", reportOpen)
        outState.putString("reportNote", reportNote)
        super.onSaveInstanceState(outState)
    }

    private fun openLocation(location: HistoricLocation) {
        selectedLocation = location
        screen = Screen.Card
    }

    private fun openMap() {
        selectedLocation = null
        screen = Screen.Map
    }

    private fun openViewer() {
        if (selectedLocation?.reconstruction == null) return
        checkGeneration++
        readyForInstall = false
        requestedInstall = false
        screen = Screen.Viewer
    }

    private fun openCard() {
        diagnostics.record("return_to_card from=${screen.name}")
        checkGeneration++
        readyForInstall = false
        requestedInstall = false
        screen = Screen.Card
    }

    private fun openReport() {
        diagnostics.record("report_opened screen=${screen.name}")
        reportOpen = true
    }

    private fun saveReport() {
        diagnostics.record("report_save_requested")
        reportSaving = true
        try {
            reportDocument.launch("tempus-ar-${System.currentTimeMillis()}.txt")
        } catch (_: ActivityNotFoundException) {
            reportSaving = false
            Toast.makeText(this, R.string.report_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun openRevolve() {
        if (selectedLocation?.reconstruction == null) return
        when {
            selectedSite == null -> screen = Screen.GeoSiteUnavailable
            !BuildConfig.HAS_ARCORE_API_KEY -> screen = Screen.GeoNotConfigured
            !hasValidatedInternet() -> showArOffline()
            !hasGeospatialConsent -> screen = Screen.GeoConsent
            else -> checkArSupport()
        }
    }

    private fun acceptGeospatialConsent() {
        getPreferences(MODE_PRIVATE).edit().putBoolean("geospatialConsent", true).apply()
        checkArSupport()
    }

    private fun openPolicy(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.geo_link_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkArSupport() {
        if (screen == Screen.Checking) return
        if (!hasValidatedInternet()) {
            showArOffline()
            return
        }
        val generation = ++checkGeneration
        diagnostics.record("ar_requested")
        readyForInstall = false
        screen = Screen.Checking
        ArCoreApk.getInstance().checkAvailabilityAsync(applicationContext) { availability ->
            if (isFinishing || isDestroyed || generation != checkGeneration) return@checkAvailabilityAsync
            diagnostics.record("arcore_availability status=$availability camera_granted=${hasCameraPermission()}")
            when {
                availability == ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> screen = Screen.Unsupported
                !availability.isSupported -> screen = Screen.CheckFailed
                else -> {
                    val missingPermission = permissionScreen()
                    when {
                        missingPermission != null -> screen = missingPermission
                        resumed -> requestArInstall()
                        else -> readyForInstall = true
                    }
                }
            }
        }
    }

    private fun requestArInstall() {
        readyForInstall = false
        if (!hasValidatedInternet()) {
            showArOffline()
            return
        }
        permissionScreen()?.let {
            screen = it
            return
        }
        try {
            screen = when (ArCoreApk.getInstance().requestInstall(this, !requestedInstall)) {
                ArCoreApk.InstallStatus.INSTALLED -> {
                    requestedInstall = false
                    Screen.Ar
                }
                ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                    requestedInstall = true
                    Screen.Installing
                }
            }
        } catch (error: Exception) {
            handleArError(error)
        }
    }

    private fun retry() {
        requestedInstall = false
        openRevolve()
    }

    private fun showArOffline() {
        diagnostics.record("historical_ar internet_unavailable")
        requestedInstall = false
        screen = Screen.ArOffline
    }

    private fun hasCameraPermission() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun hasPreciseLocation() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun permissionScreen(): Screen? = when {
        !hasCameraPermission() -> Screen.Camera
        !hasPreciseLocation() -> Screen.GeoPermission
        else -> null
    }

    private fun requestLocation() {
        if (askedForLocation && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            openAppSettings()
        } else {
            askedForLocation = true
            locationPermissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun requestCamera() {
        if (askedForCamera && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            openAppSettings()
        } else {
            askedForCamera = true
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun handleArError(error: Exception) {
        if (screen == Screen.Map || screen == Screen.Card || screen == Screen.Viewer) return
        Log.w("TempusRevolve", "AR session failed", error)
        diagnostics.record("ar_error type=${error.javaClass.simpleName}")
        screen = when (error) {
            is SecurityException -> permissionScreen() ?: Screen.ArFailed
            is UnavailableDeviceNotCompatibleException, is UnavailableSdkTooOldException -> Screen.Unsupported
            is UnavailableArcoreNotInstalledException, is UnavailableApkTooOldException,
            is UnavailableUserDeclinedInstallationException -> Screen.InstallFailed
            is CameraNotAvailableException -> Screen.CameraUnavailable
            is CameraFramesTimeout -> Screen.NoCameraFrames
            else -> Screen.ArFailed
        }
    }
}

private enum class Screen(@StringRes val message: Int) {
    Map(R.string.map_title),
    Card(R.string.theatre_name),
    Viewer(R.string.open_viewer),
    Checking(R.string.checking),
    Installing(R.string.installing),
    Camera(R.string.camera_permission),
    GeoConsent(R.string.geo_consent),
    GeoPermission(R.string.geo_permission),
    GeoSiteUnavailable(R.string.geo_site_unavailable),
    GeoNotConfigured(R.string.geo_not_configured),
    ArOffline(R.string.geo_offline),
    Unsupported(R.string.unsupported),
    CheckFailed(R.string.check_failed),
    InstallFailed(R.string.install_failed),
    CameraUnavailable(R.string.camera_unavailable),
    NoCameraFrames(R.string.no_camera_frames),
    ArFailed(R.string.ar_failed),
    Ar(R.string.starting)
}
