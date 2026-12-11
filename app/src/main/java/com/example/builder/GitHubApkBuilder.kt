package com.example.builder

import com.example.data.model.AppBuilderProject
import com.example.data.model.BuilderTargetType
import com.example.data.model.GeneratedFileRecord
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GitHubApkBuilder(
  private val documentEngine: DocumentEngine,
) {
  private val apiClient = OkHttpClient.Builder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .followRedirects(false)
    .build()

  private val downloadClient = OkHttpClient.Builder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .build()

  suspend fun buildApk(
    project: AppBuilderProject,
    githubToken: String,
    repoNameInput: String,
    onProgress: (String) -> Unit,
  ): Result<GeneratedFileRecord> = withContext(Dispatchers.IO) {
    runCatching {
      val token = githubToken.trim()
      if (token.isBlank()) {
        throw IllegalArgumentException("GitHub Personal Access Token (repo + workflow scope) is required.")
      }
      val repoName = repoNameInput.trim()
        .replace(Regex("[^a-zA-Z0-9._-]"), "-")
        .trim('-')
        .ifBlank { "legend-built-apps" }

      onProgress("Verifying GitHub account...")
      val owner = fetchGitHubUsername(token)

      onProgress("Preparing repository $owner/$repoName...")
      val defaultBranch = ensureRepositoryExists(token, owner, repoName)

      onProgress("Uploading Android Kotlin & Gradle project files...")
      val ensuredFiles = AppBuilderTemplates.ensureProjectFiles(
        appName = project.name,
        packageName = project.packageName,
        targetType = BuilderTargetType.ANDROID_APK,
        generatedFiles = project.files,
        previewHtml = project.previewHtml,
      )
      val commitSha = pushAtomicCommit(token, owner, repoName, defaultBranch, project.name, ensuredFiles)

      onProgress("Starting GitHub Actions APK build...")
      val runId = waitForWorkflowRun(token, owner, repoName, defaultBranch, commitSha)

      onProgress("Compiling Android APK in cloud (1-3 min)...")
      pollWorkflowCompletion(token, owner, repoName, runId, onProgress)

      onProgress("Downloading compiled .apk artifact...")
      val artifactId = findApkArtifactId(token, owner, repoName, runId)
      val apkFile = downloadAndExtractApk(token, owner, repoName, artifactId, project.name)

      onProgress("Saved ${apkFile.name} to Files Vault & Downloads!")
      documentEngine.registerBinaryExport(apkFile, ExportFileFormat.APK)
    }
  }

  private fun ghRequest(token: String, path: String): Request.Builder =
    Request.Builder()
      .url("https://api.github.com$path")
      .addHeader("Authorization", "Bearer $token")
      .addHeader("Accept", "application/vnd.github+json")
      .addHeader("X-GitHub-Api-Version", "2022-11-28")

  private fun executeJson(req: Request): Pair<Int, String> {
    apiClient.newCall(req).execute().use { resp ->
      return resp.code to resp.body?.string().orEmpty()
    }
  }

  private fun fetchGitHubUsername(token: String): String {
    val (code, body) = executeJson(ghRequest(token, "/user").get().build())
    if (code !in 200..299) {
      throw IllegalStateException("GitHub token rejected (HTTP $code). Verify repo + workflow scopes.")
    }
    return JSONObject(body).optString("login").ifBlank {
      throw IllegalStateException("Could not resolve GitHub username.")
    }
  }

  private suspend fun ensureRepositoryExists(token: String, owner: String, repo: String): String {
    val (code, body) = executeJson(ghRequest(token, "/repos/$owner/$repo").get().build())
    if (code in 200..299) {
      val branch = JSONObject(body).optString("default_branch").ifBlank { "main" }
      ensureInitialCommitExists(token, owner, repo, branch)
      return branch
    }
    if (code != 404) {
      throw IllegalStateException("Unable to inspect repo $owner/$repo (HTTP $code)")
    }

    val payload = JSONObject().apply {
      put("name", repo)
      put("description", "Android apps built with LEGEND Application Builder")
      put("private", true)
      put("auto_init", true)
    }
    val (createCode, createBody) = executeJson(
      ghRequest(token, "/user/repos")
        .post(payload.toString().toRequestBody("application/json".toMediaType()))
        .build(),
    )
    if (createCode !in 200..299) {
      throw IllegalStateException("Could not create repo $repo (HTTP $createCode): ${createBody.take(160)}")
    }
    delay(2200)
    return JSONObject(createBody).optString("default_branch").ifBlank { "main" }
  }

  private fun ensureInitialCommitExists(token: String, owner: String, repo: String, branch: String) {
    val (refCode, _) = executeJson(ghRequest(token, "/repos/$owner/$repo/git/ref/heads/$branch").get().build())
    if (refCode in 200..299) return
    val readmeB64 = android.util.Base64.encodeToString(
      "# LEGEND Built Apps\n".toByteArray(Charsets.UTF_8),
      android.util.Base64.NO_WRAP,
    )
    val putPayload = JSONObject().apply {
      put("message", "Initialize repository")
      put("content", readmeB64)
      put("branch", branch)
    }
    executeJson(
      ghRequest(token, "/repos/$owner/$repo/contents/README.md")
        .put(putPayload.toString().toRequestBody("application/json".toMediaType()))
        .build(),
    )
  }

  private fun pushAtomicCommit(
    token: String,
    owner: String,
    repo: String,
    branch: String,
    appName: String,
    files: List<com.example.data.model.BuilderProjectFile>,
  ): String {
    val (refCode, refBody) = executeJson(ghRequest(token, "/repos/$owner/$repo/git/ref/heads/$branch").get().build())
    if (refCode !in 200..299) {
      throw IllegalStateException("Failed to read branch heads/$branch (HTTP $refCode)")
    }
    val baseCommitSha = JSONObject(refBody).getJSONObject("object").getString("sha")
    val (_, commitBody) = executeJson(ghRequest(token, "/repos/$owner/$repo/git/commits/$baseCommitSha").get().build())
    val baseTreeSha = JSONObject(commitBody).getJSONObject("tree").getString("sha")

    val treeArr = JSONArray()
    files.forEach { file ->
      val blobReq = JSONObject().apply {
        put("content", file.content)
        put("encoding", "utf-8")
      }
      val (bCode, bBody) = executeJson(
        ghRequest(token, "/repos/$owner/$repo/git/blobs")
          .post(blobReq.toString().toRequestBody("application/json".toMediaType()))
          .build(),
      )
      if (bCode !in 200..299) {
        throw IllegalStateException("Failed uploading ${file.path} (HTTP $bCode)")
      }
      val blobSha = JSONObject(bBody).getString("sha")
      treeArr.put(
        JSONObject().apply {
          put("path", file.path.trimStart('/'))
          put("mode", "100644")
          put("type", "blob")
          put("sha", blobSha)
        },
      )
    }

    val treePayload = JSONObject().apply {
      put("base_tree", baseTreeSha)
      put("tree", treeArr)
    }
    val (tCode, tBody) = executeJson(
      ghRequest(token, "/repos/$owner/$repo/git/trees")
        .post(treePayload.toString().toRequestBody("application/json".toMediaType()))
        .build(),
    )
    if (tCode !in 200..299) throw IllegalStateException("Failed creating git tree (HTTP $tCode)")
    val newTreeSha = JSONObject(tBody).getString("sha")

    val commitPayload = JSONObject().apply {
      put("message", "LEGEND Builder: build $appName APK")
      put("tree", newTreeSha)
      put("parents", JSONArray().put(baseCommitSha))
    }
    val (cCode, cBody) = executeJson(
      ghRequest(token, "/repos/$owner/$repo/git/commits")
        .post(commitPayload.toString().toRequestBody("application/json".toMediaType()))
        .build(),
    )
    if (cCode !in 200..299) throw IllegalStateException("Failed creating commit (HTTP $cCode)")
    val newCommitSha = JSONObject(cBody).getString("sha")

    val patchPayload = JSONObject().apply {
      put("sha", newCommitSha)
      put("force", true)
    }
    val (pCode, _) = executeJson(
      ghRequest(token, "/repos/$owner/$repo/git/refs/heads/$branch")
        .patch(patchPayload.toString().toRequestBody("application/json".toMediaType()))
        .build(),
    )
    if (pCode !in 200..299) throw IllegalStateException("Failed updating branch ref (HTTP $pCode)")
    return newCommitSha
  }

  private suspend fun waitForWorkflowRun(
    token: String,
    owner: String,
    repo: String,
    branch: String,
    commitSha: String,
  ): Long {
    var dispatched = false
    for (attempt in 0 until 15) {
      delay(3000)
      val (code, body) = executeJson(
        ghRequest(token, "/repos/$owner/$repo/actions/runs?branch=$branch&per_page=8").get().build(),
      )
      if (code in 200..299) {
        val runs = JSONObject(body).optJSONArray("workflow_runs") ?: JSONArray()
        for (i in 0 until runs.length()) {
          val r = runs.getJSONObject(i)
          if (r.optString("head_sha") == commitSha || (dispatched && i == 0)) {
            return r.getLong("id")
          }
        }
      }
      if (!dispatched && attempt == 2) {
        dispatched = true
        val payload = JSONObject().put("ref", branch)
        executeJson(
          ghRequest(token, "/repos/$owner/$repo/actions/workflows/build-apk.yml/dispatches")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build(),
        )
      }
    }
    throw IllegalStateException("GitHub Actions workflow did not start. Ensure token has 'workflow' permission.")
  }

  private suspend fun pollWorkflowCompletion(
    token: String,
    owner: String,
    repo: String,
    runId: Long,
    onProgress: (String) -> Unit,
  ) {
    val startMs = System.currentTimeMillis()
    while (System.currentTimeMillis() - startMs < 420_000L) {
      val (code, body) = executeJson(ghRequest(token, "/repos/$owner/$repo/actions/runs/$runId").get().build())
      if (code in 200..299) {
        val obj = JSONObject(body)
        val status = obj.optString("status")
        val conclusion = obj.optString("conclusion")
        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(1)
        onProgress("Cloud Gradle build: $status (${elapsedSec}s)...")
        if (status == "completed") {
          if (conclusion == "success") return
          throw IllegalStateException("Cloud APK build failed with conclusion '$conclusion'.")
        }
      }
      delay(6000)
    }
    throw IllegalStateException("Cloud APK build timed out after 7 minutes.")
  }

  private fun findApkArtifactId(token: String, owner: String, repo: String, runId: Long): Long {
    val (code, body) = executeJson(ghRequest(token, "/repos/$owner/$repo/actions/runs/$runId/artifacts").get().build())
    if (code !in 200..299) throw IllegalStateException("Failed fetching build artifacts (HTTP $code)")
    val artifacts = JSONObject(body).optJSONArray("artifacts") ?: JSONArray()
    if (artifacts.length() == 0) throw IllegalStateException("No APK artifact produced by workflow.")
    val preferred = (0 until artifacts.length())
      .map { artifacts.getJSONObject(it) }
      .firstOrNull { it.optString("name").contains("apk", ignoreCase = true) }
      ?: artifacts.getJSONObject(0)
    return preferred.getLong("id")
  }

  private fun downloadAndExtractApk(
    token: String,
    owner: String,
    repo: String,
    artifactId: Long,
    appName: String,
  ): File {
    val redirectReq = ghRequest(token, "/repos/$owner/$repo/actions/artifacts/$artifactId/zip").get().build()
    val zipBytes = apiClient.newCall(redirectReq).execute().use { resp ->
      val loc = resp.header("Location")
      if (!loc.isNullOrBlank()) {
        val blobReq = Request.Builder().url(loc).get().build()
        downloadClient.newCall(blobReq).execute().use { blobResp ->
          if (!blobResp.isSuccessful) throw IllegalStateException("Artifact blob download HTTP ${blobResp.code}")
          blobResp.body?.bytes() ?: throw IllegalStateException("Empty artifact archive")
        }
      } else {
        if (!resp.isSuccessful) throw IllegalStateException("Artifact download HTTP ${resp.code}")
        resp.body?.bytes() ?: throw IllegalStateException("Empty artifact archive")
      }
    }

    val slug = appName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "cosmic_app" }
    val outFile = File(documentEngine.exportDir, "${slug}_${System.currentTimeMillis() % 100000}.apk")
    var foundApk = false
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
          FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
          foundApk = true
          break
        }
        entry = zis.nextEntry
      }
    }
    if (!foundApk || !outFile.exists() || outFile.length() == 0L) {
      throw IllegalStateException("Downloaded artifact archive did not contain an .apk file.")
    }
    return outFile
  }
}
