import SwiftUI

/// Bottom-anchored transient toast; auto-dismisses after 2.5 s.
struct ToastOverlay: ViewModifier {
    @Environment(AppModel.self) private var model

    func body(content: Content) -> some View {
        content.overlay(alignment: .bottom) {
            if let toast = model.toast {
                Text(toast.message)
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textHi)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Theme.surface3, in: Capsule())
                    .padding(.bottom, 8)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .task(id: toast.id) {
                        try? await Task.sleep(for: .seconds(2.5))
                        if model.toast?.id == toast.id { model.toast = nil }
                    }
            }
        }
        .animation(.easeOut(duration: 0.16), value: model.toast)
    }
}

extension View {
    func toastOverlay() -> some View { modifier(ToastOverlay()) }
}
