package com.davidneto.homepage.controller;

import com.davidneto.homepage.config.ClockConfig;
import com.davidneto.homepage.config.SecurityConfig;
import com.davidneto.homepage.entity.BlogPost;
import com.davidneto.homepage.entity.StaticPage;
import com.davidneto.homepage.security.AdminRememberTokenRepository;
import com.davidneto.homepage.security.LoginRateLimiter;
import com.davidneto.homepage.service.*;
import com.davidneto.homepage.repository.WebDavUserRepository;
import com.davidneto.homepage.webdav.PerUserFileResourceFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminController.class)
@Import({SecurityConfig.class, ClockConfig.class})
@TestPropertySource(properties = {
        "app.admin.username=admin",
        "app.admin.password=testpass",
        "app.upload-dir=./uploads"
})
class AdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WebDavUserRepository webDavUserRepository;

    @MockitoBean
    private PerUserFileResourceFactory perUserFileResourceFactory;

    @MockitoBean
    private LoginRateLimiter loginRateLimiter;

    @MockitoBean
    private AdminRememberTokenRepository adminRememberTokenRepository;

    @MockitoBean
    private BlogPostService blogPostService;

    @MockitoBean
    private StaticPageService staticPageService;

    @MockitoBean
    private SocialLinkService socialLinkService;

    @MockitoBean
    private SiteConfigService siteConfigService;

    @Test
    void adminPosts_redirectsToLoginWhenNotAuthenticated() throws Exception {
        mockMvc.perform(get("/admin/posts"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminPosts_returnsPostList() throws Exception {
        when(blogPostService.getAll()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/admin/posts"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/posts"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminPages_returnsPageList() throws Exception {
        when(staticPageService.getAll()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/admin/pages"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/pages"));
    }

    private static final String EASYMDE = "/vendor/easymde/2.21.0/";

    @Test
    @WithMockUser(roles = "ADMIN")
    void postEditor_rendersWithVendoredEasyMde() throws Exception {
        mockMvc.perform(get("/admin/posts/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/post-editor"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<script src=\"" + EASYMDE + "easymde.min.js\"></script>")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "href=\"" + EASYMDE + "easymde.min.css\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("cdn.jsdelivr.net"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void pageEditor_rendersWithVendoredEasyMde() throws Exception {
        mockMvc.perform(get("/admin/pages/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/page-editor"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<script src=\"" + EASYMDE + "easymde.min.js\"></script>")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "href=\"" + EASYMDE + "easymde.min.css\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("cdn.jsdelivr.net"))));
    }

    @Test
    void vendoredEasyMde_isServedAsStaticResource() throws Exception {
        mockMvc.perform(get(EASYMDE + "easymde.min.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("easymde v2.21.0")));
        mockMvc.perform(get(EASYMDE + "easymde.min.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createPost_savesAndRedirects() throws Exception {
        BlogPost saved = new BlogPost();
        saved.setId(1L);
        when(blogPostService.save(any())).thenReturn(saved);

        mockMvc.perform(post("/admin/posts/new")
                        .with(csrf())
                        .param("title", "New Post")
                        .param("content", "# Hello")
                        .param("action", "save"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/1/edit"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createPage_savesAndRedirects() throws Exception {
        StaticPage saved = new StaticPage();
        saved.setId(1L);
        when(staticPageService.save(any())).thenReturn(saved);

        mockMvc.perform(post("/admin/pages/new")
                        .with(csrf())
                        .param("title", "Privacy Policy")
                        .param("content", "# Privacy")
                        .param("action", "save"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/pages/1/edit"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void deletePost_deletesAndRedirects() throws Exception {
        mockMvc.perform(post("/admin/posts/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts"));

        verify(blogPostService).delete(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void deletePage_deletesAndRedirects() throws Exception {
        mockMvc.perform(post("/admin/pages/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/pages"));

        verify(staticPageService).delete(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void addSocialLink_rejectsJavascriptUrl() throws Exception {
        mockMvc.perform(post("/admin/social-links")
                        .with(csrf())
                        .param("platform", "evil")
                        .param("displayName", "Evil")
                        .param("url", "javascript:alert(1)")
                        .param("sortOrder", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/social-links"));

        verify(socialLinkService, never()).save(any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void addSocialLink_acceptsHttpsUrl() throws Exception {
        mockMvc.perform(post("/admin/social-links")
                        .with(csrf())
                        .param("platform", "linkedin")
                        .param("displayName", "LinkedIn")
                        .param("url", "https://linkedin.com/in/test")
                        .param("sortOrder", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/social-links"));

        verify(socialLinkService).save(any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void settings_returnsSettingsPage() throws Exception {
        when(siteConfigService.get("site.name")).thenReturn("David Neto");
        when(siteConfigService.get("site.tagline")).thenReturn("Developer");
        when(siteConfigService.get("site.photo_path")).thenReturn("");

        mockMvc.perform(get("/admin/settings"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/settings"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void socialLinks_returnsSocialLinksPage() throws Exception {
        when(socialLinkService.getAllSorted()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/admin/social-links"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/social-links"));
    }
}
