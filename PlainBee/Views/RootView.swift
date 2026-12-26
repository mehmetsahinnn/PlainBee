import SwiftUI

struct RootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        @Bindable var app = app
        content
            .background {
                // Attached to the window so WebKit does not throttle it.
                ForEach(app.live, id: \.site) { live in
                    WebViewHost(webView: live.webView)
                        .frame(width: 1, height: 1)
                        .opacity(0.01)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .sheet(item: $app.loginSite) { LoginView(site: $0, remembers: app.hasSavedCredentials) }
            .alert("Otomatik giriş açılamadı", isPresented: $app.isAutoLoginFailurePresented) {
            } message: {
                Text("Giriş yapıldı ama şifre saklanamadı. Oturum dolunca yeniden giriş yapman gerekecek.")
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active: app.becameActive()
                case .background: Task { await app.enteredBackground() }
                default: break
                }
            }
    }

    @ViewBuilder private var content: some View {
        switch app.phase {
        case .welcome: WelcomeView()
        case .live, .sample: MainTabs()
        }
    }
}

struct WelcomeView: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        VStack(spacing: 16) {
            Spacer()
            Image(systemName: "graduationcap.fill")
                .font(.system(size: 64))
                .foregroundStyle(.tint)
                .accessibilityHidden(true)
            Text("PlainBee")
                .font(.largeTitle.bold())
            Text("Duyuruların, ödevlerin, notların ve ders dosyaların tek yerde.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            Spacer()
            Button { app.requestLogin() } label: {
                Text("İTÜ hesabınla giriş yap").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            Button("Örnek verilerle dene") { app.startSample() }
                .controlSize(.large)
        }
        .padding(24)
    }
}

struct MainTabs: View {
    enum Section: Hashable { case home, courses, announcements, menu }
    @State private var selection = Section.home

    var body: some View {
        TabView(selection: $selection) {
            Tab("Ana Sayfa", systemImage: "house", value: Section.home) {
                NavigationStack {
                    HomeView(showAnnouncements: { selection = .announcements }).ninovaDestinations()
                }
            }
            Tab("Dersler", systemImage: "books.vertical", value: Section.courses) {
                NavigationStack { CoursesView().ninovaDestinations() }
            }
            Tab("Duyurular", systemImage: "megaphone", value: Section.announcements) {
                NavigationStack {
                    AnnouncementListView(page: .announcements)
                        .navigationTitle("Duyurular")
                        .ninovaDestinations()
                }
            }
            Tab("Yemekhane", systemImage: "fork.knife", value: Section.menu) {
                NavigationStack { MenuView() }
            }
        }
    }
}

enum Route: Hashable {
    case course(Course)
    case announcement(path: String)
    case assignment(path: String)
    case courseAnnouncements(Course)
    case courseAssignments(Course)
    case files(path: String, title: String)
    case grades(Course)
    case attendance(Course)
    case info(Course)
    case graduation
    case gradePlanner
    case requirement(Requirement)
    case settings
}

extension View {
    func ninovaDestinations() -> some View {
        navigationDestination(for: Route.self) { route in
            switch route {
            case .course(let course): CourseView(course: course)
            case .announcement(let path): AnnouncementDetailView(path: path)
            case .assignment(let path): AssignmentDetailView(path: path)
            case .courseAnnouncements(let course):
                AnnouncementListView(page: .announcements(of: course)).navigationTitle("Duyurular")
            case .courseAssignments(let course):
                AssignmentListView(page: .assignments(of: course)).navigationTitle("Ödevler")
            case .files(let path, let title): FilesView(path: path, title: title)
            case .grades(let course): GradesView(course: course)
            case .attendance(let course): AttendanceView(course: course)
            case .info(let course): CourseInfoView(course: course)
            case .graduation: GraduationView()
            case .gradePlanner: GradePlannerView()
            case .requirement(let requirement): RequirementView(requirement: requirement)
            case .settings: SettingsView()
            }
        }
    }
}
