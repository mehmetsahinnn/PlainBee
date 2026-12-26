import Foundation

/// İTÜ's letter grades.
enum LetterGrade: String, CaseIterable, Codable, Identifiable, Sendable {
    case aa = "AA", baPlus = "BA+", ba = "BA", bbPlus = "BB+", bb = "BB", cbPlus = "CB+", cb = "CB", ccPlus = "CC+", cc = "CC"
    case dcPlus = "DC+", dc = "DC", ddPlus = "DD+", dd = "DD", ff = "FF", vf = "VF"

    var id: Self { self }

    var points: Double {
        switch self {
        case .aa: 4
        case .baPlus: 3.75
        case .ba: 3.5
        case .bbPlus: 3.25
        case .bb: 3
        case .cbPlus: 2.75
        case .cb: 2.5
        case .ccPlus: 2.25
        case .cc: 2
        case .dcPlus: 1.75
        case .dc: 1.5
        case .ddPlus: 1.25
        case .dd: 1
        case .ff, .vf: 0
        }
    }

    /// A graduate course is passed with at least CC.
    var isPassing: Bool { points >= LetterGrade.cc.points }

    static let passing = allCases.filter(\.isPassing)
    /// What can be expected of a course: a passing grade, or failing it.
    static let expectable = passing + [.ff]
}

/// The user's assumptions about grades that do not exist yet.
struct GradePlan: Codable, Equatable, Sendable {
    struct Course: Codable, Equatable, Identifiable, Sendable {
        var id = UUID()
        /// Nil while the user has not decided which course it will be.
        let code: String?
        let name: String
        var grade: LetterGrade?
    }

    /// Expected grades of this term's courses by course code.
    var enrolled: [String: LetterGrade] = [:]
    var future: [Course] = []
    /// The attempt to repeat, by `CompletedCourse.id`. Only one course may be repeated, so there is room for just one.
    /// The id contains the term, so the plan stops applying once OBS shows the new attempt.
    var retakenID: CompletedCourse.ID?
    var retakenGrade: LetterGrade?

    /// Planned courses OBS does not know yet. Once one is on the student's record its real entry counts instead.
    func futureCourses(for graduation: Graduation) -> [Course] {
        let known = Set(graduation.completed.map { CourseOption.baseCode($0.code) } + graduation.enrolled.map(\.baseCode))
        return future.filter { course in course.code.map { !known.contains(CourseOption.baseCode($0)) } ?? true }
    }
}

/// The GPA that follows from the record and a plan, and what the rest must bring to graduate.
struct GradeForecast: Equatable, Sendable {
    enum Outlook: Equatable, Sendable {
        /// Every credit has a grade and the GPA is high enough.
        case reached
        case missed(by: Double)
        /// Any passing grades in the open credits are enough.
        case passingIsEnough
        /// `grade` in every open course is enough.
        case needs(average: Double, grade: LetterGrade)
        case unreachable(best: Double)
    }

    let gpa: Double?
    let earnedCredits: Double
    /// Credits still to come without an expected grade, whether planned or not.
    let openCredits: Double
    let outlook: Outlook

    init(_ graduation: Graduation, plan: GradePlan) {
        var points = 0.0, credits = 0.0, earned = 0.0, open = 0.0
        func add(_ grade: LetterGrade?, _ value: Double) {
            guard let grade else { open += value; return }
            points += grade.points * value
            credits += value
            if grade.isPassing { earned += value }
        }

        for course in graduation.completed {
            guard let grade = course.grade else { continue }
            // The new grade of a repeated course replaces the old one, better or worse.
            add((plan.retakenID == course.id ? plan.retakenGrade : nil) ?? grade, course.credits)
        }
        for course in graduation.enrolled { add(plan.enrolled[course.code], Graduation.usualCredits) }
        for course in plan.futureCourses(for: graduation) { add(course.grade, Graduation.usualCredits) }
        open += max(0, graduation.requiredCredits - earned - open)

        gpa = credits > 0 ? points / credits : nil
        earnedCredits = earned
        openCredits = open
        outlook = Self.outlook(points: points, credits: credits, open: open, required: graduation.requiredGPA)
    }

    private static func outlook(points: Double, credits: Double, open: Double, required: Double) -> Outlook {
        let tolerance = 1e-9
        let missing = required * (credits + open) - points
        guard open > 0 else {
            return missing <= tolerance ? .reached : .missed(by: missing / credits)
        }
        let average = missing / open
        if average <= LetterGrade.cc.points + tolerance { return .passingIsEnough }
        guard let grade = LetterGrade.passing.last(where: { $0.points >= average - tolerance }) else {
            return .unreachable(best: (points + LetterGrade.aa.points * open) / (credits + open))
        }
        // Rounded up, so the number shown is really enough.
        return .needs(average: ((average - tolerance) * 100).rounded(.up) / 100, grade: grade)
    }
}
