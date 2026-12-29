package dev.auvia

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class VoicePackIntegrityTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun packReadinessRejectsMissingEmptyDirectoryAndOversizedFiles() {
        val root = directory.newFolder("voice")
        val configs = listOf("LICENSE", "F1.json")
        val graphs = setOf("encoder")
        assertFalse(completeVoiceFiles(root, configs, graphs))
        File(root, "LICENSE").writeText("license")
        File(root, "F1.json").mkdir()
        File(root, "encoder.onnx").writeText("graph")
        assertFalse(completeVoiceFiles(root, configs, graphs))
        File(root, "F1.json").delete()
        File(root, "F1.json").createNewFile()
        assertFalse(completeVoiceFiles(root, configs, graphs))
        File(root, "F1.json").writeText("{}")
        assertTrue(completeVoiceFiles(root, configs, graphs))
        RandomAccessFile(File(root, "F1.json"), "rw").use { it.setLength(VOICE_CONFIG_MAX + 1) }
        assertFalse(completeVoiceFiles(root, configs, graphs))
    }

    @Test fun checksumsRejectChangesAndMissingOrEmptyFiles() = runBlocking {
        val file = directory.newFile("graph.onnx")
        val knownHash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertFalse(voiceFileMatches(file, knownHash))
        file.writeText("abc")
        assertTrue(voiceFileMatches(file, knownHash))
        file.writeText("abd")
        assertFalse(voiceFileMatches(file, knownHash))
        file.delete()
        assertFalse(voiceFileMatches(file, knownHash))
    }
}
