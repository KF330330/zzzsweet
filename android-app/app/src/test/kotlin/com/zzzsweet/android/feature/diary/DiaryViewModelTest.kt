package com.zzzsweet.android.feature.diary

import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.DiaryData
import com.zzzsweet.android.core.network.dto.UploadImageData
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * DiaryViewModel 单测：日记图片编辑状态机（载入/上传/删除/保存带 images）。
 */
class DiaryViewModelTest {

    private lateinit var dispatcher: TestDispatcher
    private lateinit var diaryApi: DiaryApi

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        diaryApi = mockk()
        // init{} 调 refresh() → list()
        coEvery { diaryApi.list() } returns ApiResponse(data = emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel() = DiaryViewModel(diaryApi, mockk(relaxed = true)).apply { ioDispatcher = dispatcher }

    @Test
    fun `open loads editorImages from detail`() = runTest(dispatcher) {
        coEvery { diaryApi.get("1") } returns ApiResponse(
            data = DiaryData(id = "1", title = "t", content = "c", images = listOf("u1", "u2"), createdAt = "", updatedAt = "")
        )
        val vm = newViewModel()
        advanceUntilIdle()
        vm.open("1")
        advanceUntilIdle()
        assertEquals(listOf("u1", "u2"), vm.uiState.value.editorImages)
        assertNotNull(vm.uiState.value.editing)
    }

    @Test
    fun `uploadImage appends and removeEditorImage drops`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/u.jpg"))
        val vm = newViewModel()
        advanceUntilIdle()
        vm.openNew()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(1)) }
        vm.uploadImage(file)
        advanceUntilIdle()
        assertEquals(listOf("http://h/u.jpg"), vm.uiState.value.editorImages)
        vm.removeEditorImage("http://h/u.jpg")
        assertTrue(vm.uiState.value.editorImages.isEmpty())
        file.delete()
    }

    @Test
    fun `save new diary sends images in create request`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/u.jpg"))
        coEvery { diaryApi.create(any()) } returns ApiResponse(
            data = DiaryData(id = "1", title = "标题", content = "正文", images = listOf("http://h/u.jpg"), createdAt = "", updatedAt = "")
        )
        val vm = newViewModel()
        advanceUntilIdle()
        vm.openNew()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(1)) }
        vm.uploadImage(file)
        advanceUntilIdle()
        vm.save("标题", "正文")
        advanceUntilIdle()
        coVerify { diaryApi.create(match { it.images == listOf("http://h/u.jpg") && it.title == "标题" }) }
        file.delete()
    }
}
