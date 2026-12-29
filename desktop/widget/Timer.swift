import AppKit

/// The focus timer in the menu bar, for the app: the time left, and a menu to pause, extend or end it.
/// It is only there while a session or a break runs.

private final class MenuTimer: NSObject {
    var item: NSStatusItem?
    var clock: Timer?
    var ends = Date()
    var left: Double? // while it is paused
    var press: (@convention(c) (Int32) -> Void)? { didSet { early.forEach { press?($0) }; early = [] } }
    /// Chosen before the app was ready, as when a button of a notification started it.
    var early: [Int32] = []

    func show(name: String, isBreak: Bool, more: Int, ends: Date, left: Double?) {
        self.ends = ends
        self.left = left
        let item = self.item ?? NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        self.item = item
        if let button = item.button {
            button.image = NSImage(systemSymbolName: isBreak ? "cup.and.saucer.fill" : left == nil ? "flag.fill" : "pause.fill", accessibilityDescription: "Uphill")
            button.imagePosition = .imageLeading
            button.font = .monospacedDigitSystemFont(ofSize: NSFont.systemFontSize, weight: .regular)
            button.toolTip = name
        }
        let menu = NSMenu()
        menu.addItem(withTitle: name.count > 40 ? name.prefix(39) + "…" : name, action: nil, keyEquivalent: "")
        menu.addItem(.separator())
        for (tag, title) in [(1, left == nil ? "Pause" : "Resume"), (2, "Add \(more) Minutes"), (3, isBreak ? "End Break" : "End Session"), (0, ""), (4, "Open Uphill")] {
            if tag == 0 { menu.addItem(.separator()); continue }
            let entry = NSMenuItem(title: title, action: #selector(chosen), keyEquivalent: "")
            entry.target = self
            entry.tag = tag
            menu.addItem(entry)
        }
        item.menu = menu
        tick()
    }

    func hide() {
        clock?.invalidate()
        clock = nil
        if let item { NSStatusBar.system.removeStatusItem(item) }
        item = nil
    }

    /// Shows the time left, and plans to do so again when the next second begins.
    private func tick() {
        clock?.invalidate()
        clock = nil
        let now = max(0, left ?? ends.timeIntervalSinceNow), s = Int(now.rounded(.up))
        item?.button?.title = s >= 3600 ? String(format: " %d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: " %d:%02d", s / 60, s % 60)
        if left != nil || now <= 0 { return }
        let next = Timer(timeInterval: now - Double(s - 1) + 0.01, repeats: false) { [weak self] _ in self?.tick() }
        RunLoop.main.add(next, forMode: .common) // also while a menu is open
        clock = next
    }

    @objc private func chosen(_ entry: NSMenuItem) { press?(Int32(entry.tag)) }
}

private let menuTimer = MenuTimer()

/// For a notification's buttons.
func tellApp(_ choice: Int32) {
    DispatchQueue.main.async { if let press = menuTimer.press { press(choice) } else { menuTimer.early.append(choice) } }
}

/// `press` is told which entry was chosen: 1 pause or resume, 2 more time, 3 end, 4 open Uphill, 5 the task is done, 6 it isn't yet.
@_cdecl("uphill_timer_start")
public func timerStart(_ press: @escaping @convention(c) (Int32) -> Void) { DispatchQueue.main.async { menuTimer.press = press } }

/// `json` is {name, break, more, ends, left}: `ends` in seconds since 1970, `left` in seconds and only while paused. Empty to take it away.
@_cdecl("uphill_timer_show")
public func timerShow(_ json: UnsafePointer<CChar>) {
    let now = (try? JSONSerialization.jsonObject(with: Data(String(cString: json).utf8))) as? [String: Any]
    DispatchQueue.main.async {
        guard let now, let name = now["name"] as? String, let ends = now["ends"] as? Double else { return menuTimer.hide() }
        menuTimer.show(name: name, isBreak: now["break"] as? Bool ?? false, more: now["more"] as? Int ?? 5, ends: Date(timeIntervalSince1970: ends), left: now["left"] as? Double)
    }
}
