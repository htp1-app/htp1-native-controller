import SwiftUI

/// "Cinema Native" design tokens.
/// Dark-first; the single amber accent marks selected/active/primary only.
enum Theme {
    // MARK: Color

    static let bg = Color(hex: 0x0D0D10)
    static let surface1 = Color(hex: 0x17171B)
    static let surface2 = Color(hex: 0x1E1E23)
    static let surface3 = Color(hex: 0x26262C)
    static let surfaceQuiet = Color(hex: 0x131317)
    static let surfaceInset = Color(hex: 0x101013)

    static let textHi = Color(hex: 0xF2EFE9)
    static let textMid = Color(hex: 0xA29C8F)
    static let textLow = Color(hex: 0x8A857A)
    static let textDisabled = Color(hex: 0x57554F)
    static let textControl = Color(hex: 0xE5E1D8)

    static let accent = Color(hex: 0xE0A458)
    static let accentText = Color(hex: 0xF0C684)
    static let onAccent = Color(hex: 0x141310)
    static let selectedFill = Color(hex: 0x33322E)

    static let readout = Color(hex: 0xF7E9CF)

    static let warnSurface = Color(hex: 0x1D1712)
    static let warnBorder = Color(hex: 0x4A3517)
    static let warnText = Color(hex: 0xD9A556)

    /// Reserved for FAULT states only (Dirac engine error) — the one place
    /// the no-red rule yields, because "broken" must not read as "selected".
    static let errorText = Color(hex: 0xE0685C)

    /// Status-dot green (engaged/healthy), mirroring the device web UI's
    /// badge semantics. Dots only — never text or fills.
    static let okDot = Color(hex: 0x64B27E)

    /// Primary amber fill with a subtle top-light gradient — used on
    /// selected tiles and primary action buttons instead of flat accent.
    static let accentFill = LinearGradient(
        colors: [Color(hex: 0xEAB271), Color(hex: 0xDD9E4E)],
        startPoint: .top, endPoint: .bottom
    )

    // MARK: Shape

    static let radiusCard: CGFloat = 14
    static let radiusCardLg: CGFloat = 16
    static let radiusTile: CGFloat = 11
    static let radiusSegmentOuter: CGFloat = 10
    static let radiusSegment: CGFloat = 8

    // MARK: Spacing / size

    static let pageGutter: CGFloat = 16
    static let cardPadding: CGFloat = 14
    static let gridGap: CGFloat = 8
    static let hitTargetMin: CGFloat = 48
    static let stepperPrimary: CGFloat = 54

    // MARK: Type — Dynamic Type-native

    /// The numeral voice: SF Rounded with tabular (monospaced) digits —
    /// warm and polished, and columns stay stable while values change.
    static func numeric(_ style: Font.TextStyle = .body, weight: Font.Weight = .medium) -> Font {
        .system(style, design: .rounded).weight(weight).monospacedDigit()
    }

    /// UI text rides the system text styles so Dynamic Type just works.
    static let title = Font.title3.weight(.semibold)          // ~20 semibold
    static let rowTitle = Font.body.weight(.semibold)         // ~17 semibold
    static let control = Font.callout                         // ~16
    static let label = Font.subheadline                       // ~15
    static let controlLabel = Font.footnote                   // ~13
    static let sectionLabel = Font.caption2                   // ~11, tracked + uppercased
}

extension Color {
    init(hex: UInt32) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}

/// Uppercase tracked section label ("INPUT", "UPMIXER", "NOW PLAYING").
struct SectionLabel: View {
    let text: String

    var body: some View {
        Text(text.uppercased())
            .font(Theme.sectionLabel)
            .kerning(1.4)
            .foregroundStyle(Theme.textLow)
            .accessibilityAddTraits(.isHeader)
    }
}

struct Card<Content: View>: View {
    var padding: CGFloat = Theme.cardPadding
    /// Optional richer fill (e.g. the hero's gradient); defaults to surface/1.
    var fill: AnyShapeStyle? = nil
    @ViewBuilder let content: Content

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                fill ?? AnyShapeStyle(Theme.surface1),
                in: RoundedRectangle(cornerRadius: Theme.radiusCard)
            )
            // Hairline light-catch edge — cheap depth on every card.
            .overlay(
                RoundedRectangle(cornerRadius: Theme.radiusCard)
                    .strokeBorder(Theme.textHi.opacity(0.045), lineWidth: 1)
            )
    }
}

extension Theme {
    /// Hero-card fill: a touch more presence than a flat surface.
    static let heroFill = AnyShapeStyle(LinearGradient(
        colors: [Color(hex: 0x1C1C22), Color(hex: 0x141418)],
        startPoint: .topLeading, endPoint: .bottomTrailing
    ))
}

/// Liquid Glass where the OS offers it (iOS 26+), material fallback below.
extension View {
    @ViewBuilder
    func liquidGlass<S: InsettableShape>(tint: Color, interactive: Bool = false, in shape: S) -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(
                interactive ? Glass.regular.tint(tint).interactive() : Glass.regular.tint(tint),
                in: shape
            )
        } else {
            self
                .background(.ultraThinMaterial, in: shape)
                .background(tint, in: shape)
                .overlay(shape.strokeBorder(Theme.textHi.opacity(0.05), lineWidth: 1))
        }
    }
}

/// The one press response for every control (foundations motion tokens:
/// 120–160 ms ease-out). Reduce Motion degrades the scale to a pure fade.
struct PressableButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? 0.97 : 1)
            .opacity(configuration.isPressed ? 0.82 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}

extension ButtonStyle where Self == PressableButtonStyle {
    static var pressable: PressableButtonStyle { PressableButtonStyle() }
}

/// The Monolith mark, ghosted — brand presence for empty/connection states.
struct GhostMark: View {
    var size: CGFloat = 160

    var body: some View {
        Image("LaunchMark")
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .opacity(0.14)
            .accessibilityHidden(true)
    }
}

/// One accent link style app-wide.
struct AccentLink: View {
    let title: String
    let url: URL

    var body: some View {
        Link(destination: url) {
            HStack(spacing: 4) {
                Text(title)
                Image(systemName: "arrow.up.right")
                    .font(.caption2.weight(.semibold))
            }
            .font(Theme.label.weight(.medium))
            .foregroundStyle(Theme.accentText)
        }
    }
}
