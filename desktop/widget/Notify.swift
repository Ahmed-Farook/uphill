import AppKit
import UserNotifications

/// Reminders, for the app. macOS is given the coming ones in advance and shows them itself, whether Uphill
/// is open or not.

private final class Presenter: NSObject, UNUserNotificationCenterDelegate {
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler show: @escaping (UNNotificationPresentationOptions) -> Void) {
        show([.banner, .list, .sound]) // even while Uphill is in front
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler done: @escaping () -> Void) {
        // The app's own link brings its window back, which may be closed while the wallpaper runs.
        let types = Bundle.main.object(forInfoDictionaryKey: "CFBundleURLTypes") as? [[String: Any]]
        if let scheme = (types?.first?["CFBundleURLSchemes"] as? [String])?.first, let link = URL(string: "\(scheme)://open") { NSWorkspace.shared.open(link) }
        done()
    }
}

private let presenter = Presenter()

@_cdecl("uphill_notify_start")
public func notifyStart() { UNUserNotificationCenter.current().delegate = presenter }

/// 0 if the user hasn't been asked, 1 if they said no, 2 if they said yes.
@_cdecl("uphill_notify_status")
public func notifyStatus() -> Int32 {
    let answered = DispatchSemaphore(value: 0)
    var status: Int32 = 0
    UNUserNotificationCenter.current().getNotificationSettings {
        status = $0.authorizationStatus == .notDetermined ? 0 : $0.authorizationStatus == .denied ? 1 : 2
        answered.signal()
    }
    _ = answered.wait(timeout: .now() + 2)
    return status
}

@_cdecl("uphill_notify_ask")
public func notifyAsk() { UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in } }

/// Replaces everything still to come with `json`: a list of {id, title, text, at, sound}, `at` in seconds since 1970.
/// `sound` is a file in the app, or empty for none; without it, the system's own is heard.
@_cdecl("uphill_notify_schedule")
public func notifySchedule(_ json: UnsafePointer<CChar>) {
    let list = (try? JSONSerialization.jsonObject(with: Data(String(cString: json).utf8))) as? [[String: Any]] ?? []
    let center = UNUserNotificationCenter.current()
    center.removeAllPendingNotificationRequests()
    for item in list {
        guard let id = item["id"] as? String, let title = item["title"] as? String, let at = item["at"] as? Double else { continue }
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = item["text"] as? String ?? ""
        let sound = item["sound"] as? String
        content.sound = sound == "" ? nil : sound.map { UNNotificationSound(named: UNNotificationSoundName($0)) } ?? .default
        let when = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: Date(timeIntervalSince1970: at))
        center.add(UNNotificationRequest(identifier: id, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: when, repeats: false)))
    }
}

/// Shows one right away, without a sound: the app plays its own.
@_cdecl("uphill_notify_now")
public func notifyNow(_ title: UnsafePointer<CChar>, _ text: UnsafePointer<CChar>) {
    let content = UNMutableNotificationContent()
    content.title = String(cString: title)
    content.body = String(cString: text)
    UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "focus-over", content: content, trigger: nil))
}
