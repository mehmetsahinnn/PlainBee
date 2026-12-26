import SwiftUI

@main
struct PlainBeeApp: App {
    @State private var app = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(app)
                .environment(\.locale, Locale(identifier: "tr_TR"))
        }
    }
}
