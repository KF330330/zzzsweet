package com.zzzsweet.android.feature.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.analytics.AnalyticsTracker
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.dto.DiaryCreateRequest
import com.zzzsweet.android.core.network.dto.DiaryData
import com.zzzsweet.android.core.network.dto.DiaryUpdateRequest
import com.zzzsweet.android.core.network.safeApiCall
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class DiaryUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val diaries: List<DiaryData> = emptyList(),
    /** 正在编辑的日记（null 表示列表页） */
    val editing: DiaryData? = null,
    /** 当前编辑中的图片 URL 列表（与正文一起保存） */
    val editorImages: List<String> = emptyList(),
    val uploadingImage: Boolean = false,
    val saving: Boolean = false,
    val saveDone: Boolean = false,
)

@HiltViewModel
class DiaryViewModel @Inject constructor(
    private val diaryApi: DiaryApi,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiaryUiState())
    val uiState: StateFlow<DiaryUiState> = _uiState.asStateFlow()

    /** 图片压缩所在调度器（默认后台 IO；单测注入测试调度器，使 advanceUntilIdle 可推进） */
    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = safeApiCall { diaryApi.list() }) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, diaries = result.data.data.orEmpty()) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    /** 打开编辑：列表项不含 content，需拉取详情 */
    fun open(id: String) {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = safeApiCall { diaryApi.get(id) }) {
                is ApiResult.Success ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            editing = result.data.data,
                            editorImages = result.data.data?.images.orEmpty(),
                        )
                    }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun openNew() {
        _uiState.update {
            it.copy(
                editing = DiaryData(id = "", title = "", content = "", createdAt = "", updatedAt = ""),
                editorImages = emptyList(),
            )
        }
    }

    fun closeEditor() {
        _uiState.update { it.copy(editing = null, editorImages = emptyList(), saveDone = false) }
    }

    /** 上传一张图片（拍照/相册返回的本地文件），成功后追加到 editorImages */
    fun uploadImage(file: File) {
        _uiState.update { it.copy(uploadingImage = true, error = null) }
        viewModelScope.launch {
            val toUpload = withContext(ioDispatcher) { DiaryImageUpload.compressForUpload(file) }
            when (val r = DiaryImageUpload.upload(diaryApi, toUpload)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(uploadingImage = false, editorImages = it.editorImages + r.data) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(uploadingImage = false, error = r.message) }
            }
        }
    }

    fun removeEditorImage(url: String) {
        _uiState.update { it.copy(editorImages = it.editorImages - url) }
    }

    fun save(title: String, content: String) {
        val editing = _uiState.value.editing ?: return
        if (title.isBlank()) {
            _uiState.update { it.copy(error = "标题不能为空") }
            return
        }
        val images = _uiState.value.editorImages
        _uiState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = if (editing.id.isEmpty()) {
                safeApiCall { diaryApi.create(DiaryCreateRequest(title, content, images)) }
            } else {
                safeApiCall { diaryApi.update(editing.id, DiaryUpdateRequest(title, content, images)) }
            }
            when (result) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(saving = false, saveDone = true, editing = null, editorImages = emptyList()) }
                    analyticsTracker.track("diary.saved", props = mapOf("from" to "diary"))
                    refresh()
                }
                is ApiResult.Error ->
                    _uiState.update { it.copy(saving = false, error = result.message) }
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            when (val result = safeApiCall { diaryApi.delete(id) }) {
                is ApiResult.Success -> refresh()
                is ApiResult.Error -> _uiState.update { it.copy(error = result.message) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
