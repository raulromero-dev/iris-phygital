import SwiftUI

// ---------------------------------------------------------------- profile / settings (Draft 3, 2026-12-01)
// Frames 05-profile-settings (the tab), -device, -device-unpair, -sweep-settings, -notification-settings,
// -data-privacy-alt and -export-sheet. Not built: account frames (no accounts), Display (Hide stays as is).
// The app's rows that have no frame (room, my devices, trusted contact, Debug, Discreet mode) follow
// under "More". Port of app/…/Settings.kt.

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
                let on = 1 + (p.thermal ? 1 : 0) + (p.haptics ? 1 : 0)
                PrefRow(ic: .sweep, title: "Sweep", sub: "\(on) of 3 checks on", onClick: { open("sweep") }) {
                    ForEach(Array([(Ic.wifi, true), (.thermo, p.thermal), (.vibrate, p.haptics)].enumerated()), id: \.offset) { _, x in
                        Ico(x.0, x.1 ? TextHi : TextLo, 15).frame(width: 30, height: 30)
                            .background(x.1 ? Color.white.opacity(0.16) : .clear, in: Circle())
                            .overlay(Circle().stroke(Color.white.opacity(x.1 ? 0 : 0.3), lineWidth: 1))
                    }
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
            DiscreetCard()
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
                RowItem(.wifi, "Wi-Fi + BLE scan", "Cameras and trackers that transmit. Always on.", square: true) { PToggle(true, { _ in }, enabled: false) }
                HLine()
                RowItem(.thermo, "Thermal", "From your Iris device", square: true) { PToggle(p.thermal, { p.thermal = $0 }) }
                HLine()
            }
            GlassCard(pad: 12) {
                Eyebrow("While you sweep", TextHi)
                RowItem(.vibrate, "Haptics", "The device pulses faster as signals get stronger", square: true) {
                    PToggle(p.haptics, { p.haptics = $0 }, enabled: connected)
                }
                HLine()
                RowItem(.sound, "Sound", "Off keeps it discreet", square: true) { PToggle(!p.quiet, { p.quiet = !$0 }, enabled: connected) }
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

// ---- Notifications (05-profile-notification-settings)
private struct NotifySettings: View {
    let a: ProfileActions; let onBack: () -> Void
    var body: some View {
        let p = Prefs.shared, discreet = Discreet.shared.enabled
        Page {
            Header("Settings", "Notifications", onBack: onBack)
            GlassCard(pad: 16) {
                Eyebrow("What your lock screen shows", TextHi)
                VGap(12)
                HStack(spacing: 14) {
                    Ico(discreet ? .heat : .target, CocoBlack, 24).frame(width: 46, height: 46).background(LightPill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(discreet ? "Weather" : "Iris").tf(18, .medium).foregroundStyle(TextHi)
                        Text(discreet ? "Forecast updated." : "Sweep finished · 2 devices to look at").ts(.bodySmall)
                    }
                    Spacer(minLength: 0)
                    Text("now").ts(.bodySmall)
                }
                .padding(14).background(Color.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                VGap(8)
                Text(discreet ? "Discreet mode is on: notifications look like a weather app's." : "With Discreet mode on, they look like a weather app's.").ts(.label)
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
    @State private var export = false
    @State private var erase = false

    var body: some View {
        let all = EvidenceLog.shared.entries
        Page {
            Header("Settings", "Data & Privacy", onBack: onBack)
            GlassCard(pad: 16) {
                Eyebrow("On this phone", TextHi)
                VGap(12)
                HStack(spacing: 10) {
                    ForEach(Array([(all.count, "Log entries"), (all.reduce(0) { $0 + $1.photos.count }, "Photos"), (all.reduce(0) { $0 + $1.notes.count }, "Notes")].enumerated()),
                            id: \.offset) { _, x in
                        VStack(alignment: .leading, spacing: 0) {
                            Text("\(x.0)").tf(34, .medium).foregroundStyle(TextHi)
                            Text(x.1).ts(.bodySmall).lineLimit(1)
                        }
                        .padding(14).frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.white.opacity(0.10), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }
                }
                VGap(12)
                HStack(spacing: 8) { Ico(.lock, Good, 16); Text("Stored only on this phone. Never uploaded.").ts(.bodySmall, TextHi) }
            }
            GlassCard(pad: 12) {
                Eyebrow("Your data", TextHi)
                RowItem(.doc, "Export report", "PDF evidence report or CSV", square: true) {
                    Text("Export").tf(16).foregroundStyle(TextHi).padding(.horizontal, 14).padding(.vertical, 8)
                        .background(Color.white.opacity(0.16), in: Capsule()).tappable { export = true }
                }
                HLine()
                RowItem(.download, "Download my data", "Log, photos and notes as a ZIP", onClick: { if let z = Exporter.zip() { a.onExport([z]) } }, square: true) { Chevron() }
            }
            GlassCard(pad: 12) {
                RowItem(.alert, "Erase all data", "Log, photos, and notes · can't be undone", onClick: { erase = true }, titleColor: AccentText,
                        iconBg: Accent.opacity(0.2), iconTint: AccentText, square: true) { Chevron() }
            }
        }
        .d3Sheet(isPresented: $export) { ExportSheet(a: a) { export = false } }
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
