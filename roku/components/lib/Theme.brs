' The five themes, matching the Android app. Colours are 0xRRGGBBAA. Images for each theme
' (background glow, button, focus ring, gloss, masks) are in pkg:/images/themes/<id>/.

function allThemes() as object
    return [
        { id: "glass", name: "Midnight Glass", desc: "Glossy frosted glass", bg: "0x070B18FF", surface: "0x111827FF", surfaceHigh: "0x1C2438FF", primary: "0x22D3EEFF", secondary: "0x8B5CF6FF", onPrimary: "0xFFFFFFFF", text: "0xF1F5F9FF", muted: "0x94A3B8FF", glossy: true }
        { id: "aurora", name: "Aurora Gloss", desc: "Vivid teal and pink", bg: "0x0A0618FF", surface: "0x1A1230FF", surfaceHigh: "0x261B42FF", primary: "0x2DD4BFFF", secondary: "0xEC4899FF", onPrimary: "0xFFFFFFFF", text: "0xFFFFFFFF", muted: "0xC4B5FDFF", glossy: true }
        { id: "oled", name: "OLED Minimal", desc: "Pure black and flat", bg: "0x000000FF", surface: "0x141414FF", surfaceHigh: "0x1F1F1FFF", primary: "0x22D3EEFF", secondary: "0x22D3EEFF", onPrimary: "0x001014FF", text: "0xFAFAFAFF", muted: "0x8A8A8AFF", glossy: false }
        { id: "slate", name: "Slate Soft", desc: "Soft grey-blue, violet", bg: "0x1B1F2AFF", surface: "0x232838FF", surfaceHigh: "0x2C3244FF", primary: "0x818CF8FF", secondary: "0x6366F1FF", onPrimary: "0xFFFFFFFF", text: "0xE5E7EBFF", muted: "0x8B93A7FF", glossy: false }
        { id: "frost", name: "Frost Light", desc: "Bright, icy and glossy", bg: "0xE8EEFBFF", surface: "0xFFFFFFFF", surfaceHigh: "0xEEF2FFFF", primary: "0x4F46E5FF", secondary: "0x0EA5E9FF", onPrimary: "0xFFFFFFFF", text: "0x0F172AFF", muted: "0x475569FF", glossy: true }
    ]
end function

function themeById(id as dynamic) as object
    themes = allThemes()
    for each t in themes
        if t.id = id then return t
    end for
    return themes[0]
end function

function themeImage(t as object, name as string) as string
    return "pkg:/images/themes/" + t.id + "/" + name
end function
