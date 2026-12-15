import SwiftUI
import UIKit

/*
 * DoRe design tokens on iPhone, copied from design/tokens.json (the one platform-neutral source; Android's
 * Theme.kt mirrors the same file). Brand is shared; navigation, sheets and controls stay native.
 */
enum Palette {
    private static func dyn(_ light: UInt32, _ dark: UInt32, alphaLight: CGFloat = 1, alphaDark: CGFloat = 1) -> Color {
        Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark, alpha: alphaDark) : UIColor(hex: light, alpha: alphaLight) })
    }
    static let canvas = dyn(0xFAF8F3, 0x141414)
    static let surface = dyn(0xF3F0E8, 0x1E1E1D)
    static let surfaceRaised = dyn(0xECE8DD, 0x2A2A28)
    static let bar = dyn(0xFFFDF8, 0x1A1A19)
    static let ink = dyn(0x1C1A17, 0xF2F0EA)
    static let inkMuted = dyn(0x5E5D59, 0x9A978F)
    /** 8% ink hairline (light), 10% (dark). */
    static let hairline = dyn(0x1C1A17, 0xF2F0EA, alphaLight: 0x14 / 255.0, alphaDark: 0x1A / 255.0)
    static let primary = dyn(0x1C1A17, 0xF2F0EA)
    static let onPrimary = dyn(0xFAF8F3, 0x141414)
    /** The one jewel tone: small marks only, never behind text, at most 5% of a screen. */
    static let gold = dyn(0xA8843A, 0xCDAE6E)
    /** Gold that may carry words (passes WCAG AA on the canvas). */
    static let goldText = dyn(0x8A6A2B, 0xD8BC80)
    static let danger = dyn(0xA8423D, 0xE08A84)
    static let sand = dyn(0xEADFC0, 0xD9C48A)
    static let sage = dyn(0xD5E2D3, 0xA8C3AA)
    static let mist = dyn(0xD6DEE8, 0xA9BBD3)
    static let clay = dyn(0xEAD9D6, 0xD4B2AE)
    static let accents = [sand, sage, mist, clay]
    /** Dark text on accent tiles in both themes. */
    static let onAccent = Color(UIColor(hex: 0x111111, alpha: 1))
}

extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }
}

/** Type roles from tokens.json, scaled with Dynamic Type relative to the closest system style. */
enum Typo {
    static func sans(_ size: CGFloat, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        let name: String
        switch weight {
        case .semibold, .bold, .heavy, .black: name = "Inter-SemiBold"
        case .medium: name = "Inter-Medium"
        default: name = "Inter-Regular"
        }
        return .custom(name, size: size, relativeTo: style).monospacedDigit()
    }
    static func serif(_ size: CGFloat, relativeTo style: Font.TextStyle = .title) -> Font { .custom("InstrumentSerif-Regular", size: size, relativeTo: style) }

    /** The lowercase "dore" wordmark (Pinyon Script, OFL), same as Android: 34 pt in the chat header, 72 on sign-in. */
    static func wordmark(_ size: CGFloat) -> Font { .custom("PinyonScript-Regular", size: size, relativeTo: .largeTitle) }

    static let display = serif(40, relativeTo: .largeTitle)   // 40/44, -0.02 em
    static let title = serif(28, relativeTo: .title)          // 28/32, -0.01 em
    static let answer = sans(17, relativeTo: .body)           // 17/26
    static let body = sans(16, relativeTo: .callout)          // 16/26
    static let small = sans(14, relativeTo: .subheadline)
    static let overline = sans(12, .medium, relativeTo: .caption)
    /** Extra line spacing that turns the system leading into the token line heights. */
    static let answerSpacing: CGFloat = 26 - 17 * 1.21
    static let bodySpacing: CGFloat = 26 - 16 * 1.21
}

enum Radius { static let control: CGFloat = 8; static let card: CGFloat = 16; static let sheet: CGFloat = 24 }
enum Space { static let xs: CGFloat = 4; static let s: CGFloat = 8; static let m: CGFloat = 12; static let l: CGFloat = 16; static let xl: CGFloat = 24; static let xxl: CGFloat = 32 }

/** Motion tokens: exact durations and curves, no overshoot; Reduce Motion turns them off. */
enum Motion {
    static let press = 0.090, out = 0.120, hover = 0.150, panel = 0.200, indicator = 0.240, sheet = 0.300, image = 0.600
    static func ui(_ d: Double) -> Animation { .timingCurve(0.2, 0.8, 0.2, 1, duration: d) }
    static func enter(_ d: Double) -> Animation { .timingCurve(0.22, 1, 0.36, 1, duration: d) }
    static func move(_ d: Double) -> Animation { .timingCurve(0.65, 0, 0.35, 1, duration: d) }
}

/** Haptics from tokens.json: light on send and on the source capsule, medium on long press. */
enum Haptics {
    static func light() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
    static func medium() { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
}

/** Press feel: settles to 98.5% and 1 pt down while held, in 90 ms. */
struct PressStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? 0.985 : 1)
            .offset(y: configuration.isPressed && !reduceMotion ? 1 : 0)
            .animation(reduceMotion ? nil : Motion.ui(Motion.press), value: configuration.isPressed)
    }
}

/** The ink main button. */
struct PrimaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        PressStyle().makeBody(configuration: configuration)
            .font(Typo.sans(16, .medium))
            .foregroundStyle(Palette.onPrimary)
            .padding(.horizontal, Space.xl).padding(.vertical, Space.m)
            .frame(minHeight: 44)
            .background(Capsule().fill(Palette.primary))
    }
}

/** A one-pixel hairline. */
struct Hairline: View {
    @Environment(\.displayScale) private var scale
    var body: some View { Rectangle().fill(Palette.hairline).frame(height: 1 / scale) }
}

/** The "dore" wordmark in ink. */
struct Wordmark: View {
    var size: CGFloat = 34
    var body: some View { Text("dore").font(Typo.wordmark(size)).foregroundStyle(Palette.ink).accessibilityLabel("DoRe") }
}

/** Overline label: 12 pt medium, tracked, upper case. */
struct Overline: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(text.uppercased()).font(Typo.overline).tracking(12 * 0.08).foregroundStyle(Palette.inkMuted) }
}
