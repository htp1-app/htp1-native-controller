import SwiftUI

@main
struct Htp1App: App {
    @State private var model = AppModel()
    @State private var beqCatalog = BeqCatalogModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .environment(beqCatalog)
                .preferredColorScheme(.dark)
                .task {
                    model.start()
                    // Test hook: open the BEQ picker for UI automation.
                    if ProcessInfo.processInfo.environment["HTP1_SHOW_BEQ"] == "1" {
                        model.beqPickerShown = true
                    }
                    await beqCatalog.loadIfNeeded()
                }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active { model.onForeground() }
                }
        }
    }
}
