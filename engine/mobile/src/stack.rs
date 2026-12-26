use crate::StackEntry;

/// Structured open-source stack registry mirroring the Artefact / PdfCraft-Android base
/// requested for Box's upcoming Liquid Glass UI redefine.
pub fn open_source_stack() -> Vec<StackEntry> {
    vec![
        entry("Platform", "Rust and its crates", "Core engine language and libraries", "MIT OR Apache-2.0", "https://rust-lang.org/"),
        entry(
            "Interface",
            "PdfCraft for Android",
            "Rust + UniFFI Android architecture",
            "MIT OR Apache-2.0",
            "https://github.com/bearcraft-studios/pdfcraft-android",
        ),
        entry("Interface", "UniFFI", "Joins Android Kotlin to Rust engines", "MPL-2.0", "https://github.com/mozilla/uniffi-rs"),
        entry("Interface", "JNA", "JNI bridge used by UniFFI Kotlin bindings", "Apache-2.0", "https://github.com/java-native-access/jna"),
        entry(
            "Interface",
            "AndroidLiquidGlass",
            "GPU blur and AGSL lens backdrop library",
            "Apache-2.0",
            "https://github.com/Kyant0/AndroidLiquidGlass",
        ),
        entry(
            "Interface",
            "AndroidLiquidGlassView",
            "Velocity squash-and-stretch reference",
            "MIT",
            "https://github.com/QmDeve/AndroidLiquidGlassView",
        ),
        entry("Interface", "Jetpack Compose & AndroidX", "UI toolkit and Kotlin coroutines", "Apache-2.0", "https://developer.android.com/jetpack"),
        entry(
            "Interface",
            "ZXing Android Embedded",
            "Offline QR scanner capture",
            "Apache-2.0",
            "https://github.com/journeyapps/zxing-android-embedded",
        ),
        entry("Interface", "ZXing Core", "Offline barcode/QR decoding", "Apache-2.0", "https://github.com/zxing/zxing"),
        entry("Icons & Art", "Lucide", "Clean vector stroke icons", "ISC", "https://lucide.dev/"),
        entry("Typefaces", "Outfit", "UI display and body typeface", "OFL-1.1", "https://github.com/Outfitio/Outfit-Fonts"),
        entry("Typefaces", "Plus Jakarta Sans", "Interface typeface", "OFL-1.1", "https://github.com/tokotype/PlusJakartaSans"),
        entry("Typefaces", "Bricolage Grotesque", "Display grotesque typeface", "OFL-1.1", "https://github.com/ateliertriay/bricolage"),
        entry("Typefaces", "Fraunces", "Soft display serif typeface", "OFL-1.1", "https://github.com/undercasetype/Fraunces"),
        entry("Typefaces", "DM Serif Display", "Editorial serif typeface", "OFL-1.1", "https://github.com/googlefonts/dm-fonts"),
        entry("Typefaces", "Doto", "Dot-matrix display typeface", "OFL-1.1", "https://github.com/oliverlalan/Doto"),
        entry("Typefaces", "Dancing Script", "Script typeface", "OFL-1.1", "https://github.com/googlefonts/DancingScript"),
        entry("Typefaces", "Source Sans 3 & Source Serif 4", "Adobe open-source text typefaces", "OFL-1.1", "https://github.com/adobe-fonts"),
        entry("Typefaces", "Inter", "UI sans typeface", "OFL-1.1", "https://github.com/rsms/inter"),
        entry("Typefaces", "Ubuntu Font", "Fallback/display font (download optional)", "Ubuntu Font Licence 1.0", "https://design.ubuntu.com/font"),
    ]
}

fn entry(category: &str, name: &str, role: &str, license: &str, url: &str) -> StackEntry {
    StackEntry { category: category.to_string(), name: name.to_string(), role: role.to_string(), license: license.to_string(), url: url.to_string() }
}
