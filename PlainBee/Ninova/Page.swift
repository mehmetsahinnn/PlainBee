import Foundation

/// A page of an İTÜ site and how it becomes `Value`.
struct Page<Value: Decodable & Sendable>: Hashable, Sendable {
    enum Content: Hashable, Sendable {
        /// HTML, turned into JSON by this function in `Extractors.js`.
        case html(extractor: String)
        case json
    }

    let site: Site
    let path: String
    let content: Content
    let cacheKey: String

    /// A Ninova page.
    init(path: String, extractor: String) {
        site = .ninova
        self.path = path
        content = .html(extractor: extractor)
        cacheKey = path
    }

    /// A JSON service of the portal.
    init(portalService path: String, cacheKey: String) {
        site = .portal
        self.path = path
        content = .json
        self.cacheKey = cacheKey
    }

    /// An answer that `OBSSource` puts together from several services of OBS.
    init(obs answer: OBSSource.Answer) {
        site = .obs
        path = answer.rawValue
        content = .json
        cacheKey = answer.rawValue
    }
}

extension Page where Value == [Course] {
    static var courses: Self { Page(path: "/Kampus?1", extractor: "courses") }
}

extension Page where Value == [Announcement] {
    static var announcements: Self { Page(path: "/Kampus?1/Duyurular", extractor: "announcements") }
    static func announcements(of course: Course) -> Self { Page(path: course.path + "/Duyurular", extractor: "announcements") }
}

extension Page where Value == AnnouncementDetail {
    static func announcement(_ path: String) -> Self { Page(path: path, extractor: "announcement") }
}

extension Page where Value == [Assignment] {
    static var assignments: Self { Page(path: "/Kampus?1/Odevler", extractor: "assignments") }
    static func assignments(of course: Course) -> Self { Page(path: course.path + "/Odevler", extractor: "assignments") }
}

extension Page where Value == AssignmentDetail {
    static func assignment(_ path: String) -> Self { Page(path: path, extractor: "assignment") }
}

extension Page where Value == [FileItem] {
    static func files(_ path: String) -> Self { Page(path: path, extractor: "files") }
}

extension Page where Value == GradeBook {
    static func grades(of course: Course) -> Self { Page(path: course.path + "/Notlar", extractor: "grades") }
}

extension Page where Value == [LabeledSection] {
    static func attendance(of course: Course) -> Self { Page(path: course.path + "/Yoklama", extractor: "attendance") }
}

extension Page where Value == DailyMenu {
    static func menu(_ meal: Meal, vegan: Bool, on day: Date) -> Self {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = MenuSelection.calendar.timeZone
        formatter.dateFormat = "dd.MM.yyyy"
        let date = formatter.string(from: day)
        let kind = "itu-\(meal.rawValue)-yemegi-\(vegan ? "vegan" : "genel")"
        // The same values the portal's own page sends. %27 is a quote, which ASP.NET expects around strings.
        let excluded = vegan ? "ana-yemek" : "vejeteryan"
        return Page(
            portalService: "/apps/default/service/service.aspx/GetFoodMenu2?notIncludeKey=%27\(excluded)%27&ogunKey=%27\(kind)%27&date=%27\(date)%27",
            cacheKey: "portal-menu-\(kind)-\(date)")
    }
}

extension Page where Value == Graduation {
    static var graduation: Self { Page(obs: .graduation) }
}

extension Page where Value == ExamCalendar {
    static var exams: Self { Page(obs: .exams) }
}

extension Page where Value == CourseInfo {
    static func info(of course: Course) -> Self { Page(path: course.path + "/SinifBilgileri", extractor: "info") }
}
