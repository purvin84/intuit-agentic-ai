package com.intuit.marketing.trends.crawler.engine;

import com.intuit.marketing.trends.common.model.CrawlResult;
import com.intuit.marketing.trends.crawler.sanitizer.HtmlSanitizer;
import io.github.bonigarcia.wdm.WebDriverManager;
import lombok.extern.slf4j.Slf4j;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Selenium headless Chrome engine with advanced anti-detection stealth patches.
 *
 * Injects stealth JavaScript via CDP Page.addScriptToEvaluateOnNewDocument
 * BEFORE the target page loads, defeating bot managers (Akamai, Cloudflare,
 * PerimeterX) that fingerprint during page load.
 *
 * Stealth patches:
 * - navigator.webdriver → undefined (before any JS runs)
 * - navigator.plugins → fake plugin list (headless has 0)
 * - WebGL renderer → Intel Iris (headless returns SwiftShader)
 * - window.chrome.runtime → present (headless omits it)
 * - navigator.permissions.query → real behavior
 * - window.outerWidth/Height → match inner (headless mismatch)
 */
@Slf4j
public class SeleniumEngine implements CrawlEngine {

    private final HtmlSanitizer htmlSanitizer;
    private static volatile boolean driverSetup = false;

    private static final int PAGE_LOAD_TIMEOUT_SECONDS = 30;
    private static final int RENDER_WAIT_SECONDS = 8; // Increased for heavy JS sites

    /**
     * Stealth script injected via CDP BEFORE any page JavaScript executes.
     * Covers the top signals that Akamai/Cloudflare/PerimeterX check.
     */
    private static final String STEALTH_SCRIPT = """
            // 1. navigator.webdriver
            Object.defineProperty(navigator, 'webdriver', {get: () => undefined});
            delete navigator.__proto__.webdriver;

            // 2. navigator.plugins (headless has length 0 — dead giveaway)
            Object.defineProperty(navigator, 'plugins', {
                get: () => {
                    const arr = [
                        {name:'Chrome PDF Plugin', filename:'internal-pdf-viewer'},
                        {name:'Chrome PDF Viewer', filename:'mhjfbmdgcfjbbpaeojofohoefgiehjai'},
                        {name:'Native Client', filename:'internal-nacl-plugin'}
                    ];
                    arr.item = i => arr[i];
                    arr.namedItem = n => arr.find(p => p.name === n);
                    arr.refresh = () => {};
                    return arr;
                }
            });

            // 3. navigator.languages
            Object.defineProperty(navigator, 'languages', {
                get: () => ['en-US', 'en']
            });

            // 4. WebGL renderer (headless returns "Google SwiftShader")
            const getParam = WebGLRenderingContext.prototype.getParameter;
            WebGLRenderingContext.prototype.getParameter = function(param) {
                if (param === 37445) return 'Intel Inc.';
                if (param === 37446) return 'Intel Iris OpenGL Engine';
                return getParam.call(this, param);
            };

            // 5. window.chrome object (missing in headless)
            if (!window.chrome) {
                window.chrome = {};
            }
            if (!window.chrome.runtime) {
                window.chrome.runtime = {
                    connect: function() {},
                    sendMessage: function() {}
                };
            }

            // 6. Permissions API (headless returns 'denied' for notifications)
            const origQuery = window.navigator.permissions.query;
            window.navigator.permissions.query = (params) =>
                params.name === 'notifications'
                    ? Promise.resolve({state: Notification.permission})
                    : origQuery(params);

            // 7. outerWidth/outerHeight match (headless can mismatch)
            Object.defineProperty(window, 'outerWidth', {get: () => window.innerWidth});
            Object.defineProperty(window, 'outerHeight', {get: () => window.innerHeight});

            // 8. Iframe contentWindow (some detectors check this)
            try {
                Object.defineProperty(HTMLIFrameElement.prototype, 'contentWindow', {
                    get: function() {
                        return window;
                    }
                });
            } catch(e) {}
            """;

    public SeleniumEngine(HtmlSanitizer htmlSanitizer) {
        this.htmlSanitizer = htmlSanitizer;
    }

    @Override
    public CrawlResult.SubPageResult crawlPage(String url,
            com.intuit.marketing.trends.common.model.AuthConfig auth) {
        // Selenium is used for JS-rendered public pages as a fallback.
        ensureDriverSetup();
        ChromeDriver driver = null;
        try {
            driver = createHeadlessDriver();

            // Inject stealth patches BEFORE navigation
            Map<String, Object> cdpParams = new HashMap<>();
            cdpParams.put("source", STEALTH_SCRIPT);
            driver.executeCdpCommand("Page.addScriptToEvaluateOnNewDocument", cdpParams);

            driver.get(url);

            // Wait for document.readyState === "complete"
            new WebDriverWait(driver, Duration.ofSeconds(PAGE_LOAD_TIMEOUT_SECONDS))
                    .until(d -> ((JavascriptExecutor) d)
                            .executeScript("return document.readyState").equals("complete"));

            // Extra wait for JS frameworks to render
            Thread.sleep(RENDER_WAIT_SECONDS * 1000L);

            // Dismiss cookie/consent overlays
            dismissOverlays(driver);

            // Scroll to trigger lazy-loaded content
            ((JavascriptExecutor) driver).executeScript(
                    "window.scrollTo(0, document.body.scrollHeight / 2)");
            Thread.sleep(1000);

            String pageSource = driver.getPageSource();

            if (pageSource == null || pageSource.isBlank()) {
                return failure(url, "Empty page source after rendering");
            }

            log.debug("Selenium raw HTML length for {}: {} chars", url, pageSource.length());

            String markdown = htmlSanitizer.toMarkdown(pageSource, url);

            if (markdown.length() < 50) {
                log.warn("Selenium thin content ({} chars) for: {}", markdown.length(), url);
                return failure(url, "Content too thin after rendering: " + markdown.length() + " chars");
            }

            log.info("Selenium success: {} ({} chars)", url, markdown.length());
            return CrawlResult.SubPageResult.builder()
                    .url(url).markdownContent(markdown)
                    .crawledAt(Instant.now()).success(true)
                    .build();

        } catch (Exception e) {
            log.error("Selenium error for {}: {}", url, e.getMessage());
            return failure(url, e.getMessage());
        } finally {
            if (driver != null) {
                try { driver.quit(); } catch (Exception ignored) {}
            }
        }
    }

    private void dismissOverlays(WebDriver driver) {
        try {
            ((JavascriptExecutor) driver).executeScript("""
                (function() {
                    var selectors = [
                        '[id*="accept"]', '[class*="accept"]',
                        '[id*="consent"]', '[class*="consent"]',
                        '[id*="agree"]', '[class*="agree"]',
                        'button[data-testid*="accept"]',
                        '.cookie-banner button', '.cookie-notice button',
                        '#onetrust-accept-btn-handler',
                        '.cc-btn.cc-dismiss',
                        '[class*="cookie"] button'
                    ];
                    for (var i = 0; i < selectors.length; i++) {
                        try {
                            var btn = document.querySelector(selectors[i]);
                            if (btn && btn.offsetParent !== null) { btn.click(); return; }
                        } catch(e) {}
                    }
                    document.querySelectorAll(
                        '.overlay, .modal, [class*="cookie"], [class*="consent"], [id*="gdpr"]'
                    ).forEach(function(el) { try { el.remove(); } catch(e) {} });
                })()
                """);
            Thread.sleep(500);
        } catch (Exception ignored) {}
    }

    private ChromeDriver createHeadlessDriver() {
        ChromeOptions options = new ChromeOptions();
        options.addArguments("--headless=new");
        options.addArguments("--disable-blink-features=AutomationControlled");
        options.setExperimentalOption("excludeSwitches", new String[]{"enable-automation"});
        options.setExperimentalOption("useAutomationExtension", false);
        options.addArguments("--no-sandbox");
        options.addArguments("--disable-dev-shm-usage");
        options.addArguments("--disable-gpu");
        options.addArguments("--disable-extensions");
        options.addArguments("--disable-infobars");
        options.addArguments("--disable-software-rasterizer");
        options.addArguments("--window-size=1920,1080");
        options.addArguments("--disable-notifications");
        options.addArguments("--disable-popup-blocking");
        options.addArguments("--lang=en-US,en");
        options.addArguments(
                "--user-agent=Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");

        ChromeDriver driver = new ChromeDriver(options);
        driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(PAGE_LOAD_TIMEOUT_SECONDS));
        driver.manage().timeouts().scriptTimeout(Duration.ofSeconds(15));
        return driver;
    }

    private CrawlResult.SubPageResult failure(String url, String error) {
        return CrawlResult.SubPageResult.builder()
                .url(url).crawledAt(Instant.now()).success(false)
                .errorMessage(error).build();
    }

    private static synchronized void ensureDriverSetup() {
        if (!driverSetup) {
            java.util.logging.Logger.getLogger("org.openqa.selenium").setLevel(
                    java.util.logging.Level.SEVERE);
            WebDriverManager.chromedriver().setup();
            driverSetup = true;
        }
    }

    @Override
    public boolean canHandle(String url) { return true; }

    @Override
    public int priority() { return 10; }

    @Override
    public String name() { return "selenium"; }
}
