import SwiftUI

// ---------------------------------------------------------------- profile / settings (Draft 3, 2026-12-01)
// Frames 05-profile-settings (the tab), -device, -device-unpair, -sweep-settings, -notification-settings,
// -data-privacy-alt and -export-sheet. Not built: account frames (no accounts), Display (Hide stays as is).
// The app's rows that have no frame (room, my devices, trusted contact, Debug, Discreet mode) follow
// under "More". Port of app/…/Settings.kt.
// Draft 4 (2026-12-06, frames f24, f26-f30): the tab is called Settings; Display is built (discreet
// mode's disguise: Notes, Calculator or Weather, and its code/contact rows, which were a card on this
// page); Sweep settings lose "While you sweep" (Sound is Notifications' Haptics only, the device's
// haptics moved to Device); Data & Privacy puts the export choices on the page (f30).

struct ProfileActions {
    let onPair: () -> Void
    let onForget: () -> Void                    // "Unpair": stop remembering the board (Controller.forgetCompanion)
    let onSwitch: () -> Void                    // "Switch device": the pairing screen
    let onSend: (String) -> Void
    let onRoom: (String) -> Void
    let onExport: ([URL]) -> Void               // the share sheet
    let askNotify: () -> Void
}

struct ProfileScreen: View {
    let a: ProfileActions
    @State private var page: String?

    var body: some View {
        switch page {
        case "device": DeviceSettings(a: a) { page = nil }
        case "sweep": SweepSettings { page = nil }
        case "notify": NotifySettings(a: a) { page = nil }
        case "privacy": PrivacySettings(a: a) { page = nil }
        case "display": DisplaySettings { page = nil }
        case "mine": MineScreen { page = nil }
        default: SettingsHome(a: a) { page = $0 }
        }
    }
}

/// The companion in one row: white tile, name, Connected pill, battery when the board reports one.
private struct DeviceRow: View {
    var onClick: (() -> Void)? = nil
    private func linkChip(_ t: String, _ c: Color) -> some View {
        Text(t).tf(15).foregroundStyle(c).lineLimit(1).fixedSize()
            .padding(.horizontal, 10).padding(.vertical, 3).background(c.opacity(0.16), in: Capsule())
    }
    @ViewBuilder private func synced(_ s: AppState, _ link: LinkState) -> some View {
        if s.lastLineAt > 0 {
            // TimelineView: "Synced 2 s ago" keeps ticking between lines
            TimelineView(.periodic(from: .now, by: 1)) { _ in
                Text(link == .connected ? "Synced \(ago(s.lastLineAt))" : "Last seen \(ago(s.lastLineAt))").ts(.bodySmall).lineLimit(1).fixedSize()
            }
        }
    }

    var body: some View {
        let s = AppState.shared, link = s.link
        let (t, c): (String, Color) = switch link { case .connected: ("Connected", Good); case .searching: ("Searching", Warn); case .off: ("Not connected", TextLo) }
        HStack(spacing: 16) {
            Ico(.target, CocoBlack, 30).frame(width: 64, height: 64).background(LightPill, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                // board names reach 24 characters: two lines; the status chip and "Synced …" go on
                // separate lines when they don't fit side by side (it read "Synced just n…")
                Text(companionName() ?? "Iris companion").ts(.titleLarge).lineLimit(2)
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { linkChip(t, c); synced(s, link) }
                    VStack(alignment: .leading, spacing: 4) { linkChip(t, c); synced(s, link) }
                }
            }
            Spacer(minLength: 0)
            if onClick != nil { Chevron() }
        }
        .tappable(onClick)
    }
}

private struct SettingsHome: View {
    let a: ProfileActions; let open: (String) -> Void
    @State private var rename = false
    @State private var contact = false
    @State private var sos = false

    var body: some View {
        let s = AppState.shared, p = Prefs.shared, d = Discreet.shared
        let known = KnownDevices.shared.list
        Page {
            Header("", "Settings")
            GlassCard(pad: 18) {
                if Companions.shared.chosen == nil && s.link == .off && s.transport == "ble" {
                    Text("No device yet").ts(.titleLarge)
                    Text("Pair the Iris companion to sweep a room.").ts(.bodySmall)
                    VGap(12)
                    ActionButton("Pair a device", a.onPair, .light, icon: .target)
                } else { DeviceRow { open("device") } }
            }
            GlassCard(pad: 16) {
                Eyebrow("Preferences", TextHi)
                let on = 1 + (p.thermal ? 1 : 0)
                PrefRow(ic: .sweep, title: "Sweep", sub: "\(on) of 2 checks on", onClick: { open("sweep") }) {
                    ForEach(Array([(Ic.wifi, true), (.thermo, p.thermal)].enumerated()), id: \.offset) { _, x in
                        Ico(x.0, x.1 ? TextHi : TextLo, 15).frame(width: 30, height: 30)
                            .background(x.1 ? Color.white.opacity(0.16) : .clear, in: Circle())
                            .overlay(Circle().stroke(Color.white.opacity(x.1 ? 0 : 0.3), lineWidth: 1))
                    }
                }
                HLine()
                PrefRow(ic: .device, title: "Display", sub: d.enabled ? "App icon disguised as \(d.disguise.title)" : "Iris looks like Iris",
                        onClick: { open("display") }) {
                    if d.enabled { DisguiseArt(g: d.disguise, size: 30) }
                }
                HLine()
                PrefRow(ic: .bell, title: "Notifications", sub: p.quiet ? "Haptics only, no sound" : "Sound and banners", onClick: { open("notify") }) {
                    if p.quiet { Chiplet("Quiet") }
                }
                HLine()
                PrefRow(ic: .shield, title: "Data & Privacy", sub: "Stored only on this phone", onClick: { open("privacy") }) { Chiplet("Export", .download) }
            }
            GlassCard(pad: 12) {
                Eyebrow("More", TextHi)
                RowItem(.pin, "Room", s.room, onClick: { rename = true }, square: true) { Chevron() }
                HLine()
                RowItem(.device, "My devices", known.isEmpty ? "Hold a device on Sweep to mark it as yours" : "\(known.count) marked as yours",
                        onClick: { open("mine") }, square: true) { Chevron() }
                HLine()
                RowItem(.users, "Trusted contact", [d.contactName, d.contactPhone].filter { !$0.isEmpty }.joined(separator: " · ").isEmpty
                        ? "Who gets your help text" : [d.contactName, d.contactPhone].filter { !$0.isEmpty }.joined(separator: " · "),
                        onClick: { contact = true }, square: true) { Chevron() }
                HLine()
                // the board's 911 pill (2026-12-05): which number the phone reaches, and call or text (Discreet.swift)
                let sosN = Sos.shared.number, sosOwn = Sos.shared.own.trimmingCharacters(in: .whitespaces)
                RowItem(.phone, "Board's 911 button",
                        sosN.isEmpty ? "No number set" : "\(Sos.shared.text ? "Texts" : "Calls") \(sosOwn.isEmpty ? "trusted contact" : sosN)",
                        onClick: { sos = true }, square: true) { Chevron() }
                HLine()
                RowItem(.info, "Debug", "Raw lines and transport", square: true) { PToggle(s.debug, { s.debug = $0 }) }
            }
            HStack(spacing: 6) {
                Ico(.lock, TextMid, 14)
                Text("Iris · listens only · your log stays on this phone").ts(.bodySmall).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
        }
        .modifier(RenameAlert(shown: $rename, current: s.room, onDone: a.onRoom))
        .sheet(isPresented: $contact) { EmergencyContactSheet() }
        .sheet(isPresented: $sos) { SosSheet() }
    }
}

private struct PrefRow<Right: View>: View {
    let ic: Ic; let title: String; let sub: String; let onClick: () -> Void; let right: Right
    init(ic: Ic, title: String, sub: String, onClick: @escaping () -> Void, @ViewBuilder right: () -> Right) {
        self.ic = ic; self.title = title; self.sub = sub; self.onClick = onClick; self.right = right()
    }
    var body: some View {
        HStack(spacing: 12) {
            IconCircle(ic, Color.white.opacity(0.12), TextHi, square: true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).tf(19, .medium).foregroundStyle(TextHi).lineLimit(1)
                Text(sub).ts(.bodySmall).lineLimit(2)   // beside a chip "Stored only on this phone" was cut off
            }
            .layoutPriority(1)
            Spacer(minLength: 4)
            HStack(spacing: 4) { right }.fixedSize()
            Chevron()
        }
        .padding(.vertical, 12)
        .tappable(onClick)
    }
}

private struct Chiplet: View {
    let t: String; var ic: Ic? = nil
    init(_ t: String, _ ic: Ic? = nil) { self.t = t; self.ic = ic }
    var body: some View {
        HStack(spacing: 6) {
            if let ic { Ico(ic, TextHi, 14) }
            Text(t).tf(15).foregroundStyle(TextHi).lineLimit(1)
        }
        .fixedSize()
        .padding(.horizontal, 12).padding(.vertical, 6).background(Color.white.opacity(0.14), in: Capsule())
    }
}

// ---- Device (05-profile-device, -device-unpair)
private struct DeviceSettings: View {
    let a: ProfileActions; let onBack: () -> Void
    @State private var unpair = false
    @State private var forgotten = false
    @State private var naming = false
    @State private var nameDraft = ""

    var body: some View {
        let s = AppState.shared, st = s.status, dev = s.device
        let connected = s.link == .connected
        let chosen = Companions.shared.chosen
        let name = companionName()
        Page {
            Header("Settings", "Device", onBack: onBack)
            GlassCard(pad: 18) {
                // tap the row to rename the board while connected (the pencil of look v2 is gone in Draft 3)
                DeviceRow().contentShape(Rectangle()).onTapGesture { if connected { nameDraft = name ?? ""; naming = true } }
                if !connected {
                    VGap(14)
                    ActionButton(s.link == .searching ? "Searching…" : "Connect", a.onPair, .light, enabled: s.link == .off)
                }
            }
            GlassCard(pad: 18) {
                Eyebrow("About this device", TextHi)
                VGap(6)
                Fact2(k: "Model", v: "XIAO ESP32-S3 · Rev A")
                HLine(); Fact2(k: "Firmware", v: dev.map { "v\($0.fw)" } ?? "—")
                HLine(); Fact2(k: "Serial", v: chosen.map { "•••• " + $0.uuidString.replacingOccurrences(of: "-", with: "").suffix(4) } ?? "—")
                HLine(); Fact2(k: "Link", v: connected ? (s.transport == "bridge" ? "Laptop bridge" : "Bluetooth")
                               + (dev?.link == "dev" ? " · dev access" : dev?.link == "paired" ? " · paired" : "") : "—")
                HLine()
                HStack {
                    Text("Sensors").ts(.body, TextMid); Spacer()
                    HStack(spacing: 6) { Chiplet("Wi-Fi", .wifi); Chiplet("BLE", .bt); if st?.thermal != false { Chiplet("Thermal", .thermo) } }
                }
                .padding(.vertical, 10)
            }
            if connected {
                GlassCard(pad: 16) {
                    Eyebrow("Its own screen", TextHi)
                    VGap(8)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(Array(PAGE_NAMES.enumerated()), id: \.offset) { i, n in
                                Chip(n.lowercased().capitalizingFirst(), st?.page == i, { a.onSend("PAGE,\(i)") })
                            }
                        }
                    }
                    VGap(6)
                    Text("What it shows on its own screen. Tap to switch.").ts(.label)
                }
            }
            // from Sweep settings' "While you sweep" (gone in Draft 4): the device's own buzz
            GlassCard(pad: 12) {
                RowItem(.vibrate, "Haptics", "The device pulses faster as signals get stronger", square: true) {
                    PToggle(Prefs.shared.haptics, { Prefs.shared.haptics = $0 }, enabled: connected)
                }
            }
            HStack(spacing: 12) {
                ActionButton("Find device", { a.onSend("PING") }, .ghost, icon: .vibrate, enabled: connected)
                ActionButton("Unpair", { unpair = true }, .ghost, icon: .link, enabled: chosen != nil || connected)
            }
            if s.transport == "ble" { ActionButton("Switch device", a.onSwitch, .ghost, icon: .scan) }
        }
        .d3Sheet(isPresented: $unpair) {
            SheetTitle("Unpair \(name ?? "this device")?")
            SheetBody("You'll need the code on its screen to pair again. Your log stays on this phone.")
            HStack(spacing: 12) {
                ActionButton("Cancel", { unpair = false }, .ghost)
                ActionButton("Unpair", { unpair = false; a.onForget(); forgotten = true }, .accent, icon: .link)
            }
        }
        // The pairing itself is kept by iOS and by the board, out of the app's reach: to show
        // the whole pairing again (a demo), both sides have to drop it.
        .alert("To pair from scratch", isPresented: $forgotten) {
            Button("OK", role: .cancel) { onBack() }
        } message: {
            Text("1. Hold the device's button for 5 seconds until it says Phones forgotten.\n2. In Settings → Bluetooth, tap ⓘ next to Phygital and choose Forget This Device.\nThen pair again: it will ask for a new code.")
        }
        .alert("Name this device", isPresented: $naming) {
            TextField("Name", text: $nameDraft)
            Button("Save") { a.onSend("NAME," + boardNameOf(nameDraft)) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Saved on the device itself, so every paired phone sees it. It is not broadcast.")
        }
    }
}

private struct Fact2: View {
    let k: String; let v: String
    var body: some View {
        HStack {
            Text(k).ts(.body, TextMid); Spacer()
            Text(v).tf(17, .semibold).foregroundStyle(TextHi).lineLimit(1)
        }
        .padding(.vertical, 10)
    }
}

// ---- Sweep (05-profile-sweep-settings)
private struct SweepSettings: View {
    let onBack: () -> Void
    var body: some View {
        let p = Prefs.shared, connected = AppState.shared.link == .connected
        Page {
            Header("Settings", "Sweep", onBack: onBack)
            GlassCard(pad: 16) { DeviceRow() }
            GlassCard(pad: 12) {
                Eyebrow("What Iris checks", TextHi)
                RowItem(.wifi, "Wi-Fi + BLE scan", "Wireless signals from nearby devices. Always on.", square: true) { PToggle(true, { _ in }, enabled: false) }
                HLine()
                RowItem(.thermo, "Thermal", "Hot spots from electronics", square: true) { PToggle(p.thermal, { p.thermal = $0 }) }
            }
            GlassCard(pad: 16) {
                Eyebrow("Sweep mode", TextHi)
                VGap(10)
                Segmented(options: ["On demand", "Always on"], selected: p.alwaysOn ? 1 : 0) { i in
                    p.alwaysOn = i == 1
                    if i == 1 && connected && SweepRun.shared.phase != .scanning { SweepRun.shared.start() } else if i == 0 { SweepRun.shared.stop() }
                }
                VGap(10)
                Text(p.alwaysOn ? "Always on lists what was heard in the last two minutes, and uses more battery."
                     : "On demand: tap Start for a \(SweepRun.SWEEP_S) s sweep. Always on uses more battery.").ts(.bodySmall)
            }
        }
    }
}

// ---- Display (Draft 4 f28): discreet mode's disguise
private struct DisplaySettings: View {
    let onBack: () -> Void
    @State private var askCode = false
    @State private var askDigits = false
    var body: some View {
        let d = Discreet.shared
        Page {
            Header("Settings", "Display", onBack: onBack)
            GlassCard(pad: 12) {
                // on asks for a code each time (as Profile's switch did): the code is how back in
                RowItem(.lock, "Disguise app icon", "Iris shows up as the app you pick", square: true) {
                    PToggle(d.enabled, { on in if on { askCode = true } else { d.enabled = false } })
                }
            }
            GlassCard(pad: 16) {
                Eyebrow("Choose a disguise", TextHi)
                VGap(12)
                HStack(spacing: 0) {
                    ForEach(Disguise.allCases, id: \.self) { g in
                        let on = d.disguise == g
                        VStack(spacing: 8) {
                            Ico(g.ic, on ? CocoBlack : TextHi, 26).frame(width: 60, height: 60)
                                .background(on ? LightPill : Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(on ? Accent : .clear, lineWidth: 2))
                                .overlay(alignment: .topTrailing) {
                                    if on { Ico(.check, TextHi, 12).frame(width: 22, height: 22).background(Accent, in: Circle()).offset(x: 8, y: -8) }
                                }
                            Text(g.title).ts(.bodySmall, on ? TextHi : TextMid)
                        }
                        .frame(maxWidth: .infinity)
                        .tappable {
                            // the calculator takes digits only: a code with letters (or one from before
                            // 2026-12-06, unknown) is replaced first, then the disguise switches
                            if g == .calculator && d.enabled && !d.codeDigits { askDigits = true } else { d.disguise = g }
                        }
                    }
                }
            }
            GlassCard(pad: 16) {
                Eyebrow("On your home screen", TextHi)
                VGap(12)
                HStack(spacing: 14) {
                    ForEach(["Photos", "Maps", "", "Mail"], id: \.self) { n in
                        VStack(spacing: 6) {
                            if n.isEmpty { DisguiseArt(g: d.disguise, size: 52) }
                            else { RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white.opacity(0.14)).frame(width: 52, height: 52) }
                            // iOS keeps the name "Iris" under an alternate icon (Discreet.swift applyIcon)
                            Text(n.isEmpty ? "Iris" : n).ts(.label, n.isEmpty ? TextHi : TextMid)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
                .padding(.vertical, 12).background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                VGap(10)
                Text("The icon changes on your home screen; iOS keeps the name Iris under it. Iris opens as \(d.disguise.asApp). To get back in: \(d.disguise.unlockHow.prefix(1).lowercased() + d.disguise.unlockHow.dropFirst())")
                    .ts(.bodySmall).fixedSize(horizontal: false, vertical: true)
            }
            if d.enabled { DiscreetCard() }
        }
        .modifier(DiscreetCodeAlert(shown: $askCode, hideAfter: false, digits: d.disguise == .calculator))
        .modifier(DiscreetCodeAlert(shown: $askDigits, hideAfter: false, digits: true, then: { d.disguise = .calculator }))
    }
}

/// A disguise's home-screen icon, drawn like the alternate app icons (Assets.xcassets), which an app
/// can't load as images.
struct DisguiseArt: View {
    let g: Disguise; let size: CGFloat
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: size * 0.23, style: .continuous)
        ZStack {
            switch g {
            case .notes:
                shape.fill(Color(red: 0.97, green: 0.96, blue: 0.93))
                VStack(spacing: size * 0.1) {
                    Rectangle().fill(Color(red: 0.96, green: 0.76, blue: 0.23)).frame(height: size * 0.35)
                    ForEach(0..<3) { i in Rectangle().fill(Color(white: 0.78)).frame(width: size * (i == 2 ? 0.34 : 0.5), height: max(1, size * 0.03)) }
                    Spacer(minLength: 0)
                }
            case .calculator:
                shape.fill(Color(red: 0.16, green: 0.17, blue: 0.18))
                Ico(.calculator, Color(red: 0.95, green: 0.64, blue: 0.23), size * 0.55)
            case .weather:
                shape.fill(LinearGradient(colors: [Color(red: 0.24, green: 0.5, blue: 0.85), Color(red: 0.55, green: 0.77, blue: 0.95)], startPoint: .top, endPoint: .bottom))
                Ico(.sun, Color(red: 1, green: 0.78, blue: 0.18), size * 0.6)
            }
        }
        .frame(width: size, height: size).clipShape(shape)
    }
}

// ---- Notifications (05-profile-notification-settings)
private struct NotifySettings: View {
    let a: ProfileActions; let onBack: () -> Void
    var body: some View {
        let p = Prefs.shared, discreet = Discreet.shared.enabled, g = Discreet.shared.disguise
        Page {
            Header("Settings", "Notifications", onBack: onBack)
            GlassCard(pad: 16) {
                Eyebrow("What your lock screen shows", TextHi)
                VGap(12)
                HStack(spacing: 14) {
                    Ico(discreet ? g.ic : .target, CocoBlack, 24).frame(width: 46, height: 46).background(LightPill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(discreet ? g.quiet.0 : "Iris").tf(18, .medium).foregroundStyle(TextHi)
                        Text(discreet ? g.quiet.1 : "Sweep finished · 2 devices to look at").ts(.bodySmall)
                    }
                    Spacer(minLength: 0)
                    Text("now").ts(.bodySmall)
                }
                .padding(14).background(Color.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                VGap(8)
                Text(discreet ? "Discreet mode is on: notifications look like \(g.asApp)'s." : "With discreet mode on (Display), they look like \(g.asApp)'s.").ts(.label)
            }
            GlassCard(pad: 12) {
                Eyebrow("Alerts", TextHi)
                RowItem(.bell, "Allow notifications", "Sweep results and new detections", square: true) {
                    PToggle(p.notify, { p.notify = $0; if $0 { a.askNotify() } })
                }
                HLine()
                RowItem(.vibrate, "Haptics only", "No sound. The device stays quiet too.", square: true) { PToggle(p.quiet, { p.quiet = $0 }) }
            }
            GlassCard(pad: 12) {
                Eyebrow("Send me", TextHi)
                RowItem(.sweep, "Sweep finished", "When a sweep ends", square: true) { PToggle(p.notifySweep, { p.notifySweep = $0 }, enabled: p.notify) }
                HLine()
                RowItem(.alert, "Device seen again", "A device you marked as a threat shows up near you", square: true) {
                    PToggle(p.notifySeenAgain, { p.notifySeenAgain = $0 }, enabled: p.notify)
                }
            }
        }
    }
}

// ---- Data & Privacy (05-profile-data-privacy-alt) and the export sheet
private struct PrivacySettings: View {
    let a: ProfileActions; let onBack: () -> Void
    @State private var erase = false
    @AppStorage("export.pdf") private var pdf = true
    @AppStorage("export.csv") private var csv = true
    @AppStorage("export.photos") private var photos = true
    @AppStorage("export.notes") private var notes = true

    var body: some View {
        let all = EvidenceLog.shared.entries
        Page {
            Header("Settings", "Data & Privacy", onBack: onBack)
            // f30: what "Download my data" puts in, on the page (was a sheet from an Export row).
            // Remembered between visits; the Log's Export sheet still picks a range.
            GlassCard(pad: 12) {
                Eyebrow("Your data", TextHi)
                RowItem(.doc, "PDF evidence report", "Summary, timeline, photos, and notes", square: true) { PToggle(pdf, { pdf = $0 }) }
                HLine()
                RowItem(.download, "CSV data", "Every detection, for spreadsheets", square: true) { PToggle(csv, { csv = $0 }) }
                HLine()
                RowItem(.camera, "Include photos", "\(all.reduce(0) { $0 + $1.photos.count }) photos on this phone", square: true) { PToggle(photos, { photos = $0 }) }
                HLine()
                RowItem(.shield, "Include notes", "Only notes you wrote", square: true) { PToggle(notes, { notes = $0 }) }
                VGap(4)
                HStack(spacing: 8) { Ico(.lock, Good, 16); Text("\(all.count) log entries, stored only on this phone. Never uploaded.").ts(.bodySmall, TextHi) }
                    .padding(.horizontal, 4).padding(.bottom, 6)
            }
            ActionButton("Download my data", {
                a.onExport(Exporter.build(days: 0, pdf: pdf, csv: csv, photos: photos, notes: notes))
            }, .dark, icon: .download, enabled: (pdf || csv) && !all.isEmpty)
            GlassCard(pad: 12) {
                RowItem(.alert, "Erase all data", "Log, photos, and notes · can't be undone", onClick: { erase = true }, titleColor: AccentText,
                        iconBg: Accent.opacity(0.2), iconTint: AccentText, square: true) { Chevron() }
            }
        }
        .alert("Erase all data?", isPresented: $erase) {
            Button("Erase", role: .destructive) { EvidenceLog.shared.clear() }
            Button("Keep", role: .cancel) {}
        } message: {
            Text("Deletes the log, its photos and notes from this phone. This can't be undone.")
        }
    }
}

/// 05-profile-export-sheet: range, what goes in, Export. Shown inside `.d3Sheet` (from Data & Privacy
/// and from the Log's Export button).
struct ExportSheet: View {
    let a: ProfileActions; let onClose: () -> Void
    @State private var win = 1
    @State private var pdf = true
    @State private var csv = true
    @State private var photos = true
    @State private var notes = true
    private let ranges: [(String, Int64)] = [("24 h", 1), ("7 days", 7), ("30 days", 30), ("All", 0)]

    var body: some View {
        let days = ranges[win].1
        let list = Exporter.entries(since: days == 0 ? 0 : nowMs() - days * 86_400_000)
        VStack(alignment: .leading, spacing: 14) {
            SheetTitle("Export report")
            SheetBody("Creates files on this phone. Share them only with people you trust.")
            Segmented(options: ranges.map(\.0), selected: win) { win = $0 }
            VStack(spacing: 0) {
                RowItem(.doc, "PDF evidence report", "Summary, timeline, photos, and notes", square: true) { PToggle(pdf, { pdf = $0 }) }
                HLine()
                RowItem(.download, "CSV data", "Every detection, for spreadsheets", square: true) { PToggle(csv, { csv = $0 }) }
                HLine()
                RowItem(.camera, "Include photos", "\(list.reduce(0) { $0 + $1.photos.count }) photos in this range", square: true) { PToggle(photos, { photos = $0 }) }
                HLine()
                RowItem(.shield, "Include notes", "Only notes you wrote", square: true) { PToggle(notes, { notes = $0 }) }
            }
            ActionButton("Export", {
                let files = Exporter.build(days: days, pdf: pdf, csv: csv, photos: photos, notes: notes)
                onClose()
                // after the sheet has gone: iOS presents one sheet at a time
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { a.onExport(files) }
            }, .light, icon: .download, enabled: (pdf || csv) && !list.isEmpty)
        }
    }
}

// ---- My devices (the Mine list that was on Sweep before Draft 3)
private struct MineScreen: View {
    let onBack: () -> Void
    @State private var editing: Known?
    @State private var draft = ""

    var body: some View {
        let known = KnownDevices.shared.list, all = AppState.shared.cands
        Page {
            Header("Settings", "My devices", onBack: onBack)
            GlassCard(pad: 12) {
                if known.isEmpty {
                    Text("Nothing marked yet").ts(.titleMedium)
                    Text("On Sweep, hold one of your own devices (your Tile, your AirTag) to mark it as yours.").ts(.bodySmall)
                }
                ForEach(Array(known.sorted { $0.lastSeen > $1.lastSeen }.enumerated()), id: \.element) { i, k in
                    if i > 0 { HLine() }
                    let now = all.first { KnownDevices.key($0) == k.key }
                    RowItem(k.radio == "W" ? .wifi : .bt, k.label,
                            "\(k.kind)\(now.map { " · \($0.rssi) dBm now" } ?? " · not heard")\(k.rotates ? " · changes address" : "")",
                            onClick: { draft = k.label; editing = k }) { Chevron() }
                }
                if !known.isEmpty {
                    Text("Still heard, just no alerts. Tap one to rename it or put it back.").ts(.label).padding(.top, 6)
                }
            }
        }
        .alert("Your device", isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } }), presenting: editing) { k in
            TextField("Name", text: $draft)
            Button("Save") { KnownDevices.shared.rename(k, draft.trimmingCharacters(in: .whitespaces)) }
            Button("Not mine", role: .destructive) { KnownDevices.shared.remove(k) }
            Button("Cancel", role: .cancel) {}
        } message: { k in Text("\(k.kind) · \(k.mac)") }
    }
}
