import SwiftUI

struct SettingsView: View {
    @Environment(AppModel.self) private var app
    @State private var isConfirming = false

    var body: some View {
        List {
            if app.phase == .sample {
                Section {
                    Button("İTÜ hesabınla giriş yap") { app.requestLogin() }
                } footer: {
                    Text("Şu an uydurma örnek veriler gösteriliyor.")
                }
            } else {
                Section {
                    LabeledContent("Otomatik giriş", value: app.hasSavedCredentials ? "Açık" : "Kapalı")
                    if app.hasSavedCredentials {
                        Button("Kayıtlı şifreyi sil") { app.forgetCredentials() }
                    }
                } footer: {
                    Text("Şifren yalnızca bu iPhone'un Anahtar Zinciri'nde durur ve yalnızca İTÜ giriş sayfasına gönderilir.")
                }
            }
            Section {
                Button("Çıkış yap", role: .destructive) { isConfirming = true }
                    .confirmationDialog("Çıkış yapılsın mı?", isPresented: $isConfirming, titleVisibility: .visible) {
                        Button("Çıkış yap", role: .destructive) { Task { await app.signOut() } }
                    } message: {
                        Text("Oturum, kayıtlı şifre ve indirilen veriler bu telefondan silinir.")
                    }
            }
        }
        .navigationTitle("Ayarlar")
        .navigationBarTitleDisplayMode(.inline)
    }
}
