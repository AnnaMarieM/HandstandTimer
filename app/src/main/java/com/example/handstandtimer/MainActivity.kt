package com.example.handstandtimer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.scale
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The phone sits and watches all day, so keep the screen (and camera) on.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                // Android 15+ draws apps edge-to-edge; keep content clear of the status/navigation bars.
                Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) { Root() }
            }
        }
    }
}

@Composable
private fun Root() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (granted) {
        HandstandScreen()
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Camera permission is needed to detect handstands.", color = Color.White)
        }
    }
}

@Composable
private fun HandstandScreen(vm: HandstandViewModel = viewModel()) {
    val intervals by vm.intervals.collectAsState()
    val active by vm.active.collectAsState()
    val detecting by vm.detecting.collectAsState()
    val skeleton by vm.skeleton.collectAsState()
    var showSkeleton by rememberSaveable { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }

    val startOfToday = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = intervals.filter { it.start >= startOfToday }.sortedByDescending { it.start }
    val activeMs = active?.let { (now - it.start).coerceAtLeast(0) } ?: 0L
    val totalMs = today.sumOf { it.durationMs } + activeMs

    Column(Modifier.fillMaxSize()) {
        // 1) Camera
        val borderColor = if (active != null) Color(0xFF4CAF50) else Color.Transparent
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(BorderStroke(4.dp, borderColor))
        ) {
            CameraPreview(onFrame = vm::onFrame, onStopped = vm::onCameraStopped)

            // Debug skeleton overlay, switched with the toggle in the top-right corner.
            if (showSkeleton) SkeletonOverlay(skeleton)


            // Live indicator: lit while the pose is detected in the current frame.
            // (Green border = a handstand is being counted; this dot shows the raw detection,
            // so you can see when detection drops out mid-handstand.)
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .background(Color(0x99000000), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(if (detecting) Color(0xFFFFC107) else Color(0xFF555555), CircleShape)
                )
                Text(
                    if (detecting) "  DETECTING" else "  not detected",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (detecting) Color(0xFFFFC107) else Color.Gray
                )
            }
        }

        // 2) Today's total
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Today in handstand", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
                Text(formatDuration(totalMs), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Skeleton", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
                Switch(
                    checked = showSkeleton,
                    onCheckedChange = { showSkeleton = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF4CAF50),
                        checkedBorderColor = Color(0xFF4CAF50),
                        uncheckedThumbColor = Color(0xFFBDBDBD),
                        uncheckedTrackColor = Color(0xFF2A2A2A),
                        uncheckedBorderColor = Color(0xFF666666),
                    )
                )
            }
        }

        // 3) Intervals
        LazyColumn(Modifier.weight(0.8f).fillMaxWidth().padding(horizontal = 16.dp)) {
            if (active != null) {
                item {
                    IntervalRow(formatClock(active!!.start) + " – now", formatDuration(activeMs), Color(0xFF4CAF50))
                }
            }
            items(today) { i ->
                IntervalRow(
                    "${formatClock(i.start)} – ${formatClock(i.end)}",
                    formatDuration(i.durationMs),
                    Color.White
                )
            }
        }
    }
}

@Composable
private fun IntervalRow(label: String, duration: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 18.sp, color = color)
        Text(duration, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

@Composable
private fun SkeletonOverlay(frame: SkeletonFrame?) {
    if (frame == null) return
    Canvas(Modifier.fillMaxSize()) {
        // Same letterboxing as the FIT_CENTER camera preview.
        val boxW: Float
        val boxH: Float
        if (size.width / size.height > frame.aspect) {
            boxH = size.height; boxW = boxH * frame.aspect
        } else {
            boxW = size.width; boxH = boxW / frame.aspect
        }
        val left = (size.width - boxW) / 2f
        val top = (size.height - boxH) / 2f
        fun p(pt: SkeletonPoint) = Offset(left + pt.x * boxW, top + pt.y * boxH)

        for (s in frame.skeletons) {
            // Cyan = normal pass, magenta = extra 180-degree-rotated pass.
            val color = if (s.fromFlippedPass) Color(0xFFFF4DD2) else Color(0xFF00E5FF)
            for ((a, b) in SKELETON_BONES) {
                val pa = s.landmarks[a] ?: continue
                val pb = s.landmarks[b] ?: continue
                drawLine(color, p(pa), p(pb), strokeWidth = 4.dp.toPx())
            }
            for (pt in s.landmarks.values) drawCircle(color, 5.dp.toPx(), p(pt))
        }
    }
}

@Composable
private fun CameraPreview(onFrame: (Long, Boolean, SkeletonFrame) -> Unit, onStopped: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { PoseAnalyzer(onFrame) }

    DisposableEffect(Unit) {
        onDispose {
            onStopped()
            executor.shutdown()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FIT_CENTER
            }
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }
                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                analyzer.mirrored = selector == CameraSelector.DEFAULT_FRONT_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

private val clockFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

private fun formatClock(ms: Long): String = clockFormat.format(Date(ms))

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
