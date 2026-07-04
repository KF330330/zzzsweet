package com.zzzsweet.android.integration

import com.google.gson.Gson
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.dto.DiaryCreateRequest
import com.zzzsweet.android.feature.diary.DiaryImageUpload
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File

/**
 * 日记图片全链路集成测试：真实 DiaryApi + DiaryImageUpload + Retrofit，MockWebServer 扮后端。
 * 锁定 multipart 上传契约（路径/字段名/Content-Type）与「创建日记带 images 数组」契约。
 */
class DiaryImageFlowIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var diaryApi: DiaryApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        diaryApi = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(DiaryApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `uploadImage posts multipart to diaries-images and returns url`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":true,"data":{"url":"http://h/uploads/diary/u/abc.jpg"}}""")
        )
        val file = File.createTempFile("diary_test", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val result = DiaryImageUpload.upload(diaryApi, file)

        assertTrue("上传应成功", result is ApiResult.Success)
        assertEquals("http://h/uploads/diary/u/abc.jpg", (result as ApiResult.Success).data)

        val req = server.takeRequest()
        assertEquals("/api/v1/diaries/images", req.path)
        assertTrue("应为 multipart", req.getHeader("Content-Type")!!.contains("multipart/form-data"))
        val body = req.body.readUtf8()
        assertTrue("表单字段名须为 file", body.contains("name=\"file\""))
        assertTrue("应带文件名", body.contains("filename="))
        file.delete()
    }

    @Test
    fun `create diary sends images array in body`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":true,"data":{"id":"1","title":"t","content":"c","images":["http://h/x.jpg"],"created_at":"2026-06-16T00:00:00","updated_at":"2026-06-16T00:00:00"}}""")
        )

        val resp = diaryApi.create(DiaryCreateRequest(title = "t", content = "c", images = listOf("http://h/x.jpg")))

        assertEquals(listOf("http://h/x.jpg"), resp.data?.images)
        val body = server.takeRequest().body.readUtf8()
        assertTrue("创建体须含 images 数组", body.contains("\"images\":[\"http://h/x.jpg\"]"))
    }
}
