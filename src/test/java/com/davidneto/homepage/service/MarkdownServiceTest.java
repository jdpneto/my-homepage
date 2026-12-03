package com.davidneto.homepage.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownServiceTest {

    private final MarkdownService markdownService = new MarkdownService();

    @Test
    void renderHeading() {
        String html = markdownService.render("# Hello");
        assertThat(html).contains("<h1>Hello</h1>");
    }

    @Test
    void renderParagraph() {
        String html = markdownService.render("Some text");
        assertThat(html).contains("<p>Some text</p>");
    }

    @Test
    void renderCodeBlock() {
        String html = markdownService.render("```java\nint x = 1;\n```");
        assertThat(html).contains("<code");
        assertThat(html).contains("int x");
    }

    @Test
    void renderNullReturnsEmpty() {
        String html = markdownService.render(null);
        assertThat(html).isEmpty();
    }

    @Test
    void renderEmptyReturnsEmpty() {
        String html = markdownService.render("");
        assertThat(html).isEmpty();
    }

    @Test
    void renderStripsScriptTags() {
        String html = markdownService.render("<script>alert('xss')</script>");
        assertThat(html).doesNotContain("<script>");
        assertThat(html).doesNotContain("alert");
    }

    @Test
    void renderStripsOnEventHandlers() {
        String html = markdownService.render("<img src=x onerror=\"alert('xss')\">");
        assertThat(html).doesNotContain("onerror");
        assertThat(html).doesNotContain("alert");
    }

    @Test
    void renderAllowsSafeHtml() {
        String html = markdownService.render("[link](https://example.com)");
        assertThat(html).contains("<a");
        assertThat(html).contains("href");
        assertThat(html).contains("https://example.com");
    }

    @Test
    void renderHeadingAndGfmTable() {
        String html = markdownService.render("""
                ## Specs

                | Name | Value |
                |------|------:|
                | a    | 1     |
                | b    | 2     |
                """);
        assertThat(html).contains("<h2>Specs</h2>");
        assertThat(html).contains("<table>");
        assertThat(html).contains("<thead>");
        assertThat(html).contains("<tbody>");
        assertThat(html).containsPattern("<th[^>]*>Name</th>");
        assertThat(html).containsPattern("<th[^>]*>Value</th>");
        assertThat(html).containsPattern("<td[^>]*>a</td>");
        assertThat(html).containsPattern("<td[^>]*>2</td>");
        assertThat(html.indexOf("<h2>")).isLessThan(html.indexOf("<table>"));
    }
}
