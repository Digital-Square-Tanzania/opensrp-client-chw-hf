import Foundation

// Run from the Facility root: swift opensrp-chw-hf/src/test/icu/PrEPHistoryPatterns.swift
let defaultSource = "opensrp-chw-hf/src/main/java/org/smartregister/chw/hf/activity/PrEPHistoryAnswers.java"
let sourcePath = CommandLine.arguments.dropFirst().first ?? defaultSource
let source = try String(contentsOfFile: sourcePath, encoding: .utf8)
let declaration = try NSRegularExpression(
    pattern: #"Pattern\s+(\w+)\s*=\s*Pattern\.compile\(("(?:[^"\\]|\\.)*")\);"#
)
let definitions = declaration.matches(in: source, range: NSRange(source.startIndex..., in: source))
precondition(!definitions.isEmpty, "Expected History regex declarations")
var expressions: [String: NSRegularExpression] = [:]
var failed = false

for definition in definitions {
    let name = String(source[Range(definition.range(at: 1), in: source)!])
    let literal = source[Range(definition.range(at: 2), in: source)!]
    let pattern = try JSONDecoder().decode(String.self, from: Data(literal.utf8))
    do {
        expressions[name] = try NSRegularExpression(pattern: pattern)
        print("\(name): compiled on Foundation ICU")
    } catch {
        print("\(name): rejected by Foundation ICU (\(error))")
        failed = true
    }
}
if failed { exit(1) }

func check(_ name: String, _ text: String, matches expected: Bool) {
    guard let expression = expressions[name] else { preconditionFailure("Missing \(name)") }
    let matched = expression.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    precondition(matched == expected, "\(name) failed for \(text.debugDescription)")
}

check("TOKEN", "Route: {{prep_preferred_type}}", matches: true)
check("TOKEN", "{{prep_preferred_type}", matches: false)
check("ISO_DAY", "2027-01-11", matches: true)
check("NON_WHITESPACE", "\t\n\u{001C}\u{0085}\u{00A0}\u{2007}\u{202F}\u{3000}", matches: false)
check("NON_WHITESPACE", " \u{00A0}6.4 mmol/L", matches: true)
