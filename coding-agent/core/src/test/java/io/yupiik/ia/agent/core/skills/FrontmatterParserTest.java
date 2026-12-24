/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.yupiik.ia.agent.core.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FrontmatterParserTest {
    private final FrontmatterParser parser = new FrontmatterParser();

    @Test
    void readsOnlyTopLevelMetadataAndPreservesBody() {
        final var body = "\r\n# Heading\r\n  Instructions.  \n---\r\n";
        assertEquals(
                new FrontmatterParser.ParsedSkill("tool", "See https://example.test/a#b: now", body),
                parse("\uFEFF---\r\n'name' : tool\r\nmetadata:\r\n  name: nested\r\n  description: ignored\r\n"
                        + "description: See https://example.test/a#b: now # comment\r\n...\r\n" + body));
    }

    @Test
    void decodesQuotedScalarsAndKeepsHashesInsideQuotes() {
        assertEquals(
                new FrontmatterParser.ParsedSkill("it's # literal\\", "Quote: \"x\"\nA B \uD83D\uDE00", ""),
                parse("---\nname: 'it''s # literal\\' # comment\n"
                        + "\"description\": \"Quote: \\\"x\\\"\\n\\x41 \\u0042 \\U0001F600\" # comment\n---"));
    }

    @Test
    void foldsIndentedPlainAndQuotedLines() {
        assertEquals(
                new FrontmatterParser.ParsedSkill("two words\nnext paragraph", "first line\nnew paragraph", "Body"),
                parse("---\nname: 'two\n  words\n\n  next paragraph'\n"
                        + "description: first\n  line\n\n  new paragraph # comment\n---\nBody"));
        assertEquals(
                "joined without a line break",
                parse("---\ndescription: \"joined \\\n  without a line break\"\n---")
                        .description());
    }

    @Test
    void parsesLiteralScalarsWithIndentationAndChomping() {
        assertEquals(
                new FrontmatterParser.ParsedSkill("literal  \n---\n  # not a comment", "next\n\n", "Body"),
                parse("---\r\nname: |-2 # comment\r\n  literal  \r\n  ---\r\n    # not a comment\r\n\r\n"
                        + "description: |2+\r\n  next\r\n\r\n---\r\nBody"));
    }

    @Test
    void foldsBlocksWithoutFoldingParagraphsOrMoreIndentedLines() {
        assertEquals(
                "first second\n\n  indented\n  still indented\nnormal\nnew paragraph\n",
                parse("---\ndescription: >\n  first\n  second\n\n    indented\n    still indented\n"
                                + "  normal\n\n  new paragraph\n\n---")
                        .description());
    }

    @Test
    void ignoresUnsupportedAndMalformedValuesWithoutLosingOtherFields() {
        final var body = "\n# Heading\n  Instructions.  \n";
        assertEquals(
                new FrontmatterParser.ParsedSkill("working", "Instructions.", body),
                parse("---\nname: working\nname: [bad, value]\nname: \"\\uD800\"\nname: \"unterminated\n"
                        + "description: !unsupported tag\ndescription:\n  nested: not a scalar\n"
                        + "description: 'closed'junk\ndescription: |0\n  not a valid block\n---\n" + body));
    }

    @Test
    void appliesFallbacksAndTreatsPlainValuesAsStrings() {
        assertEquals(
                new FrontmatterParser.ParsedSkill("false", "null", ""),
                parse("---\nname: false\ndescription: null\n---"));
        final var body = "\n# Heading\n\n First instruction. \n";
        assertEquals(
                new FrontmatterParser.ParsedSkill("last", "First instruction.", body),
                parse("---\nname: first\nname: last\nname: ''\ndescription: before\ndescription: |\n---\n" + body));
        assertEquals(new FrontmatterParser.ParsedSkill("fallback", "# Heading", " # Heading\n"), parse(" # Heading\n"));
    }

    @Test
    void requiresAnExactLeadingAndClosingFence() {
        final var unclosed = "---\nname: ignored\n--- \n";
        assertEquals(new FrontmatterParser.ParsedSkill("fallback", "---", unclosed), parse("\uFEFF" + unclosed));
        final var later = "\n---\nname: ignored\n---\n";
        assertEquals(new FrontmatterParser.ParsedSkill("fallback", "---", later), parse(later));
    }

    @Test
    void rejectsOversizedHeadersButDoesNotLimitTheBody() {
        final var longLine = "x".repeat(256 * 1024);
        assertMarkdown("---\nname: ignored\n# " + longLine + "\n---\nBody");
        assertMarkdown("---\nname: ignored\n" + "#\n".repeat(4096) + "---\nBody");
        assertEquals(
                new FrontmatterParser.ParsedSkill("valid", "metadata", longLine),
                parse("---\nname: valid\ndescription: metadata\n---\n" + longLine));
    }

    private void assertMarkdown(final String body) {
        assertEquals(new FrontmatterParser.ParsedSkill("fallback", "---", body), parse(body));
    }

    private FrontmatterParser.ParsedSkill parse(final String raw) {
        return parser.parse(raw, "fallback");
    }
}
