package de.drmanima.jarvisclock;

/** An AI the user talks to in its own app. */
enum Ai {
    CLAUDE("Claude", "com.anthropic.claude", "[ckg]l(?:au|aw|ou|oh?)(?:de?|dt|te?)|klaus"),
    CHATGPT("ChatGPT", "com.openai.chatgpt",
            "(?:(?:t?s?ch[aeäi]t+|jet|check)[ -]?)?[gcd][ -]?[pb][ -]?t");

    final String label;
    final String packageName;
    /** Regular expression for the ways in which speech recognition writes the name, in lower case. */
    final String spoken;

    Ai(String label, String packageName, String spoken) {
        this.label = label;
        this.packageName = packageName;
        this.spoken = spoken;
    }
}
