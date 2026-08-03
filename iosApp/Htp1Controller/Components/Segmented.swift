import SwiftUI

struct SegmentOption<Value: Hashable>: Identifiable {
    let value: Value
    let label: String
    var disabled = false

    var id: Value { value }
}

/// Cinema Native segmented select. Unlike the system control, individual
/// segments can render disabled ("invalid modes render disabled, never
/// hidden), and selection uses the amber accent.
struct Segmented<Value: Hashable>: View {
    let options: [SegmentOption<Value>]
    let selection: Value
    let onSelect: (Value) -> Void

    var body: some View {
        HStack(spacing: 2) {
            ForEach(options) { option in
                let selected = option.value == selection
                Button {
                    guard !selected, !option.disabled else { return }
                    UISelectionFeedbackGenerator().selectionChanged()
                    onSelect(option.value)
                } label: {
                    Text(option.label)
                        .font(selected ? Theme.label.weight(.semibold) : Theme.label)
                        .foregroundStyle(
                            option.disabled ? Theme.textDisabled
                                : selected ? Theme.accentText : Theme.textMid
                        )
                        .frame(maxWidth: .infinity, minHeight: 40)
                        .background(
                            selected ? Theme.selectedFill : .clear,
                            in: RoundedRectangle(cornerRadius: Theme.radiusSegment)
                        )
                }
                .buttonStyle(.pressable)
                .disabled(option.disabled)
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
        .padding(3)
        .background(Theme.surfaceInset, in: RoundedRectangle(cornerRadius: Theme.radiusSegmentOuter))
        .animation(.easeOut(duration: 0.16), value: selection)
    }
}
