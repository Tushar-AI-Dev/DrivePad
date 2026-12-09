import SwiftUI

enum DrivePadTheme {
    static let bgPrimary = Color(red: 0.055, green: 0.067, blue: 0.094)     // #0E1118
    static let bgCard = Color(red: 0.090, green: 0.110, blue: 0.153)        // #171C27
    static let bgElevated = Color(red: 0.125, green: 0.153, blue: 0.212)    // #202736
    static let borderSubtle = Color.white.opacity(0.08)

    static let accentCyan = Color(red: 0.18, green: 0.78, blue: 0.96)
    static let accentAmber = Color(red: 0.98, green: 0.68, blue: 0.18)
    static let accentGreen = Color(red: 0.20, green: 0.84, blue: 0.49)
    static let accentRed = Color(red: 0.96, green: 0.30, blue: 0.34)

    static let textPrimary = Color.white
    static let textSecondary = Color.white.opacity(0.68)
    static let textMuted = Color.white.opacity(0.45)
}

struct CockpitCard<Content: View>: View {
    let title: String?
    let subtitle: String?
    @ViewBuilder let content: Content

    init(title: String? = nil, subtitle: String? = nil, @ViewBuilder content: () -> Content) {
        self.title = title
        self.subtitle = subtitle
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let title {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(DrivePadTheme.textPrimary)
                    if let subtitle {
                        Text(subtitle)
                            .font(.system(size: 11))
                            .foregroundStyle(DrivePadTheme.textMuted)
                    }
                }
            }
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(DrivePadTheme.bgCard)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(DrivePadTheme.borderSubtle, lineWidth: 1)
        )
    }
}

struct StatusPill: View {
    let label: String
    let color: Color

    var body: some View {
        HStack(spacing: 6) {
            Circle()
                .fill(color)
                .frame(width: 7, height: 7)
            Text(label)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(color)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(color.opacity(0.14), in: Capsule())
    }
}
