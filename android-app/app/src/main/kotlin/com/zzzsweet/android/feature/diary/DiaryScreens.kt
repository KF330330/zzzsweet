package com.zzzsweet.android.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.zzzsweet.android.ui.components.ErrorText
import com.zzzsweet.android.ui.components.LoadingButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryScreen(
    onBack: () -> Unit,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var deletingId by remember { mutableStateOf<String?>(null) }

    val editing = state.editing
    if (editing != null) {
        DiaryEditor(
            initialTitle = editing.title,
            initialContent = editing.content.orEmpty(),
            images = state.editorImages,
            uploadingImage = state.uploadingImage,
            saving = state.saving,
            error = state.error,
            onUploadFile = viewModel::uploadImage,
            onRemoveImage = viewModel::removeEditorImage,
            onSave = { title, content -> viewModel.save(title, content) },
            onBack = { viewModel.closeEditor() },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的日记") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { viewModel.openNew() }) {
                Icon(Icons.Default.Add, contentDescription = "新建日记")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
        ) {
            ErrorText(state.error)
            if (state.loading && state.diaries.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) { CircularProgressIndicator() }
            } else if (state.diaries.isEmpty()) {
                Text(
                    "还没有日记，点右下角开始写第一篇",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.diaries, key = { it.id }) { diary ->
                        Card(modifier = Modifier.clickable { viewModel.open(diary.id) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                diary.images?.firstOrNull()?.let { thumb ->
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                    )
                                    Spacer(modifier = Modifier.size(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(diary.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        diary.updatedAt.take(16).replace("T", " "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { deletingId = diary.id }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "删除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deletingId?.let { id ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("删除日记") },
            text = { Text("删除后无法恢复，确定删除吗？") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(id)
                    deletingId = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiaryEditor(
    initialTitle: String,
    initialContent: String,
    images: List<String>,
    uploadingImage: Boolean,
    saving: Boolean,
    error: String?,
    onUploadFile: (java.io.File) -> Unit,
    onRemoveImage: (String) -> Unit,
    onSave: (title: String, content: String) -> Unit,
    onBack: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }
    var addPhoto by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (initialTitle.isEmpty()) "新日记" else "编辑日记") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("内容") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                Spacer(modifier = Modifier.height(12.dp))
                PhotoStrip(
                    images = images,
                    uploading = uploadingImage,
                    onRemove = onRemoveImage,
                    onAdd = { addPhoto = true },
                )
                Spacer(modifier = Modifier.height(8.dp))
                ErrorText(error)
                Spacer(modifier = Modifier.height(8.dp))
                LoadingButton(
                    "保存",
                    { onSave(title.trim(), content) },
                    loading = saving,
                    enabled = title.isNotBlank(),
                )
            }
        }

        // 照片采集（非锁屏场景允许相册）。放在 Box 末尾，应用内相机才能全屏覆盖
        PhotoCaptureOverlay(
            show = addPhoto,
            allowGallery = true,
            onDismiss = { addPhoto = false },
            onFile = { addPhoto = false; onUploadFile(it) },
        )
    }
}
