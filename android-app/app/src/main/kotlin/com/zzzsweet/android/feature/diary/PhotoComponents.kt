package com.zzzsweet.android.feature.diary

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import java.io.File

/**
 * 日记照片缩略图条：横向滚动缩略图 + 删除角标 +（可选）末尾“添加”按钮。
 * @param onAdd 为 null 时只读展示（如列表/详情），不显示添加与删除。
 */
@Composable
fun PhotoStrip(
    images: List<String>,
    modifier: Modifier = Modifier,
    uploading: Boolean = false,
    dark: Boolean = false,
    onRemove: ((String) -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
) {
    val tileBg = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    val fg = if (dark) Color.White else Color.Black.copy(alpha = 0.6f)
    // 点缩略图打开的全屏大图查看器（null = 未打开）
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    LazyRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(images, key = { it }) { url ->
            Box(modifier = Modifier.size(72.dp)) {
                SubcomposeAsyncImage(
                    model = url,
                    contentDescription = "日记照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tileBg)
                        .clickable { viewerIndex = images.indexOf(url) },
                    loading = {
                        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = fg)
                        }
                    },
                    error = {
                        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.BrokenImage,
                                contentDescription = "加载失败",
                                tint = fg,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
                if (onRemove != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .clickable { onRemove(url) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "删除", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        if (onAdd != null) {
            item {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tileBg)
                        .border(1.dp, fg.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                        .clickable(enabled = !uploading, onClick = onAdd),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uploading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = fg)
                    } else {
                        Icon(Icons.Default.Add, contentDescription = "添加照片", tint = fg)
                    }
                }
            }
        }
    }

    viewerIndex?.let { idx ->
        FullImageViewer(
            images = images,
            initialIndex = idx,
            onDismiss = { viewerIndex = null },
        )
    }
}

/** 全屏大图查看器：点缩略图打开，黑底 Fit，多图可左右滑，带加载/失败态；点关闭按钮/空白或返回键退出。 */
@Composable
private fun FullImageViewer(
    images: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    if (images.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pagerState = rememberPagerState(
            initialPage = initialIndex.coerceIn(0, images.size - 1),
            pageCount = { images.size },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onDismiss() },
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                SubcomposeAsyncImage(
                    model = images[page],
                    contentDescription = "日记照片大图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    },
                    error = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("图片加载失败", color = Color.White)
                        }
                    },
                )
            }
            if (images.size > 1) {
                Text(
                    "${pagerState.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
            }
        }
    }
}

/** 选择照片来源：应用内拍照 / 系统相机 /（可选）从相册 */
@Composable
fun PhotoSourceDialog(
    allowGallery: Boolean,
    onInAppCamera: () -> Unit,
    onSystemCamera: () -> Unit,
    onGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加照片") },
        text = {
            Column {
                TextButton(onClick = onInAppCamera) { Text("📷 拍照（应用内相机）") }
                TextButton(onClick = onSystemCamera) { Text("📸 用系统相机拍照") }
                if (allowGallery) {
                    TextButton(onClick = onGallery) { Text("🖼 从相册选择") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 照片采集编排：源选择弹窗 + 系统相机/相册 launcher + 应用内 CameraX 覆盖层。
 * 拍到/选到的图统一回调 onFile(file)，由上层上传。
 * 注意：需放在一个 Box(fillMaxSize) 的最后一个子项，应用内相机才会全屏覆盖在编辑器之上。
 */
@Composable
fun PhotoCaptureOverlay(
    show: Boolean,
    allowGallery: Boolean,
    onDismiss: () -> Unit,
    onFile: (File) -> Unit,
) {
    val context = LocalContext.current
    var showInAppCamera by remember { mutableStateOf(false) }
    var pendingSystemFile by remember { mutableStateOf<File?>(null) }

    val systemCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val f = pendingSystemFile
        if (ok && f != null) onFile(f)
        pendingSystemFile = null
    }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) DiaryImageUpload.copyUriToCache(context, uri)?.let(onFile)
    }

    if (show) {
        PhotoSourceDialog(
            allowGallery = allowGallery,
            onInAppCamera = { onDismiss(); showInAppCamera = true },
            onSystemCamera = {
                onDismiss()
                val f = DiaryImageUpload.newCaptureFile(context)
                pendingSystemFile = f
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                systemCameraLauncher.launch(uri)
            },
            onGallery = {
                onDismiss()
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDismiss = onDismiss,
        )
    }
    if (showInAppCamera) {
        CameraCaptureScreen(
            onCaptured = { showInAppCamera = false; onFile(it) },
            onCancel = { showInAppCamera = false },
        )
    }
}
