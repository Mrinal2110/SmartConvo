import AVFoundation
import Speech

/**
 * Voice in and out, on the phone only: Apple's speech recogniser with on-device recognition required (so the
 * audio never leaves the iPhone) and the system voices for Listen. Android's Voice.kt counterpart.
 */
@MainActor
final class Voice: NSObject, ObservableObject, AVSpeechSynthesizerDelegate {
    @Published var listening = false
    @Published var transcript = ""
    @Published var level: Float = 0
    @Published var speaking = false
    /** The word being spoken, for word highlighting in Listen (UTF-16 range in the spoken text). */
    @Published var spokenRange: NSRange? = nil

    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    private let audio = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private let synth = AVSpeechSynthesizer()

    override init() { super.init(); synth.delegate = self }

    var canListenOnDevice: Bool { recognizer?.supportsOnDeviceRecognition ?? false }

    func startListening() async -> String? {
        let auth = await withCheckedContinuation { c in SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0) } }
        guard auth == .authorized else { return "Speech recognition is off for DoRe. Turn it on in Settings to ask by voice." }
        let mic = await AVAudioApplication.requestRecordPermission()
        guard mic else { return "The microphone is off for DoRe. Turn it on in Settings to ask by voice." }
        guard let recognizer, recognizer.isAvailable, recognizer.supportsOnDeviceRecognition else {
            return "On-device speech isn't available on this iPhone yet, so DoRe won't send your voice anywhere. You can type instead."
        }
        stopListening()
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .measurement, options: [.duckOthers, .defaultToSpeaker])
        try? session.setActive(true, options: .notifyOthersOnDeactivation)
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.requiresOnDeviceRecognition = true
        req.shouldReportPartialResults = true
        request = req
        let input = audio.inputNode
        input.removeTap(onBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { [weak self] buffer, _ in
            req.append(buffer)
            let n = Int(buffer.frameLength)
            guard n > 0, let ch = buffer.floatChannelData?[0] else { return }
            var sum: Float = 0
            for i in 0 ..< n { sum += ch[i] * ch[i] }
            let rms = (sum / Float(n)).squareRoot()
            Task { @MainActor in self?.level = min(1, rms * 12) }
        }
        audio.prepare()
        do { try audio.start() } catch { return "The microphone couldn't start." }
        transcript = ""
        listening = true
        task = recognizer.recognitionTask(with: req) { [weak self] result, error in
            Task { @MainActor in
                guard let self else { return }
                if let result { self.transcript = result.bestTranscription.formattedString }
                if error != nil || (result?.isFinal ?? false) { self.stopListening() }
            }
        }
        return nil
    }

    func stopListening() {
        guard listening || audio.isRunning else { return }
        audio.stop()
        audio.inputNode.removeTap(onBus: 0)
        request?.endAudio()
        task?.cancel()
        request = nil; task = nil
        listening = false
        level = 0
    }

    func speak(_ text: String) {
        stopSpeaking()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        let u = AVSpeechUtterance(string: text)
        u.voice = AVSpeechSynthesisVoice(language: "en-US")
        speaking = true
        synth.speak(u)
    }

    func stopSpeaking() {
        if synth.isSpeaking { synth.stopSpeaking(at: .immediate) }
        speaking = false; spokenRange = nil
    }

    nonisolated func speechSynthesizer(_ s: AVSpeechSynthesizer, willSpeakRangeOfSpeechString r: NSRange, utterance: AVSpeechUtterance) {
        Task { @MainActor in self.spokenRange = r }
    }

    nonisolated func speechSynthesizer(_ s: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor in self.speaking = false; self.spokenRange = nil }
    }
}
