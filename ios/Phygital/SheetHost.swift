import SwiftUI

// How Draft 3's bottom sheets are shown on the iPhone (2026-12-01): the system sheet, sized to its
// content (iOS 17 has no "fit" detent, so the content's height is measured), dark, with the grab bar.
// Android uses Material's ModalBottomSheet (Draft3Ui.kt Sheet). Kept in its own file so the macOS
// render harness can swap in an inline stand-in (a system sheet is a separate window there).

private struct SheetHeight: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = max(value, nextValue()) }
}

private struct D3Sheet<Inner: View>: ViewModifier {
    @Binding var shown: Bool
    let make: () -> Inner
    @State private var height: CGFloat = 360

    func body(content: Content) -> some View {
        content.sheet(isPresented: $shown) {
            SheetCard { make() }
                .fixedSize(horizontal: false, vertical: true)
                .background(GeometryReader { g in Color.clear.preference(key: SheetHeight.self, value: g.size.height) })
                .onPreferenceChange(SheetHeight.self) { if $0 > 0 { height = $0 } }
                .frame(maxHeight: .infinity, alignment: .top)
                .presentationDetents([.height(height)])
                .presentationDragIndicator(.visible)
                .presentationBackground(SheetBg)
                .presentationCornerRadius(28)
                .environment(\.colorScheme, .dark)
        }
    }
}

extension View {
    /// A Draft 3 bottom sheet (Mark it as a threat?, Try a manual check, Unpair, Export report).
    func d3Sheet<Inner: View>(isPresented: Binding<Bool>, @ViewBuilder content: @escaping () -> Inner) -> some View {
        modifier(D3Sheet(shown: isPresented, make: content))
    }
}
