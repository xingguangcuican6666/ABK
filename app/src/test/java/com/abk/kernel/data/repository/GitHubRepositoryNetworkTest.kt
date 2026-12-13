package com.abk.kernel.data.repository

import com.abk.kernel.data.api.NetworkClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GitHubRepositoryNetworkTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: GitHubRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = GitHubRepository(
            apiService = NetworkClient.createApiService(
                token = "test-token",
                baseUrl = server.url("/").toString()
            )
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun selectedBranchIsUsedForOverlayDispatchAndRuns() = runBlocking {
        val branch = "codex/abk-ui-build-flow"
        val repo = com.abk.kernel.data.model.GitHubRepo(1, "project", "me/project", false, false, "", "main")
        server.enqueue(MockResponse().setBody("""{"name":"$branch"}"""))
        server.enqueue(MockResponse().setBody(java.io.File("../overlay.yaml").readText()))
        assertTrue(repository.buildOverlay("me", repo, branch) is Result.Success)
        assertEquals("/repos/me/project/branches/codex%2Fabk-ui-build-flow", server.takeRequest().path)
        assertEquals(branch, server.takeRequest().requestUrl?.queryParameter("ref"))
        server.enqueue(MockResponse().setResponseCode(204))
        assertTrue(repository.dispatchWorkflow("me", "project", 17, emptyMap(), branch) is Result.Success)
        assertTrue(server.takeRequest().body.readUtf8().contains(""""ref":"$branch""""))
        server.enqueue(MockResponse().setBody("""{"workflow_runs":[]}"""))
        repository.listRecentRuns("me", "project", branch = branch)
        assertEquals(branch, server.takeRequest().requestUrl?.queryParameter("branch"))
    }

    @Test
    fun branchListAndMissingBranchDoNotFallBackToMain() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"id":1,"name":"project","full_name":"me/project","default_branch":"main"}"""))
        server.enqueue(MockResponse().setBody("""[{"name":"dev"},{"name":"main"}]"""))
        assertEquals(listOf("main", "dev"), (repository.buildBranches("me", "project") as Result.Success).data)
        server.enqueue(MockResponse().setResponseCode(404))
        val repo = com.abk.kernel.data.model.GitHubRepo(1, "project", "me/project", false, false, "", "main")
        assertEquals(404, (repository.buildOverlay("me", repo, "gone") as Result.Error).code)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun ownedNonForkRequiresOverlayOnItsDefaultBranch() = runBlocking {
        assertTrue(repository.ownedBuildRepository("me", "other/project") is Result.Error)
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setBody("""{"id":5,"name":"project","full_name":"me/project",
            "fork":false,"private":true,"default_branch":"release"}"""))
        val repo = (repository.ownedBuildRepository("me", "https://github.com/me/project.git") as Result.Success).data
        assertEquals("/repos/me/project", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(404))
        val error = repository.buildOverlay("me", repo) as Result.Error
        assertEquals(404, error.code)
        assertTrue(error.message.contains("overlay.yaml"))
        assertEquals("/repos/me/project/contents/overlay.yaml?ref=release", server.takeRequest().path)
        server.enqueue(MockResponse().setBody("version: 1"))
        assertTrue(repository.buildOverlay("me", repo) is Result.Error)
        server.enqueue(MockResponse().setBody("""version: 1
workflows: {gki: custom.yml}
stages: [{id: target}, {id: version}, {id: root}, {id: features}, {id: extras}]
"""))
        val overlay = (repository.buildOverlay("me", repo) as Result.Success).data
        assertEquals("custom.yml", overlay.workflows["gki"])
    }

    @Test
    fun getRepo_usesGitHubJsonAcceptByDefault() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": 1,
                      "name": "repo",
                      "full_name": "owner/repo",
                      "fork": false,
                      "default_branch": "main",
                      "private": false,
                      "html_url": "https://github.com/owner/repo"
                    }
                    """.trimIndent()
                )
        )

        val result = repository.getUserFork("owner", "repo", "owner")

        assertTrue(result is Result.Success<*>)
        val request = server.takeRequest()
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
    }

    @Test
    fun downloadReleaseAssetText_requestsOctetStreamAndReturnsPemBody() = runBlocking {
        val pem = """
            -----BEGIN PUBLIC KEY-----
            MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtestkeytestkeytest
            -----END PUBLIC KEY-----
        """.trimIndent()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/repos/owner/repo/releases/1/assets?per_page=100&page=1" -> MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        [
                          {
                            "id": 99,
                            "name": "abk-artifact-signing-public.pem",
                            "size": 120,
                            "content_type": "application/x-pem-file",
                            "browser_download_url": "https://example.com/key.pem"
                          }
                        ]
                        """.trimIndent()
                    )
                "/repos/owner/repo/releases/assets/99" -> {
                    val body = if (request.getHeader("Accept") == "application/octet-stream") {
                        pem
                    } else {
                        """
                        {
                          "id": 99,
                          "name": "abk-artifact-signing-public.pem",
                          "browser_download_url": "https://example.com/key.pem"
                        }
                        """.trimIndent()
                    }
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(body)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val result = repository.downloadReleaseAssetText(
            owner = "owner",
            repo = "repo",
            releaseId = 1L,
            assetName = "abk-artifact-signing-public.pem"
        )

        assertEquals(Result.Success(pem), result)
        server.takeRequest()
        val downloadRequest = server.takeRequest()
        assertEquals("application/octet-stream", downloadRequest.getHeader("Accept"))
    }
}
