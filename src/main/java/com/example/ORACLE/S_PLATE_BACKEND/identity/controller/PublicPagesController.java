package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AccountLifecycleService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

@RestController
public class PublicPagesController {

    private final AccountLifecycleService accountLifecycleService;

    public PublicPagesController(AccountLifecycleService accountLifecycleService) {
        this.accountLifecycleService = accountLifecycleService;
    }

    @GetMapping(value = "/account-deletion", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> accountDeletionPage() {
        return ResponseEntity.ok(renderDeletionHtml(null, false));
    }

    @PostMapping(value = "/account-deletion", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> submitAccountDeletion(
            @RequestParam("email") String email,
            @RequestParam("password") String password,
            @RequestParam(value = "reason", required = false) String reason,
            HttpServletRequest request
    ) {
        try {
            accountLifecycleService.deleteAccountByCredentials(email, password, reason, request.getRemoteAddr());
            return ResponseEntity.ok(renderDeletionHtml(
                    "Your account has been permanently deleted and personal identifiers have been anonymized.",
                    false
            ));
        } catch (ApiException ex) {
            return ResponseEntity.status(ex.getStatus()).body(renderDeletionHtml(ex.getMessage(), true));
        }
    }

    @GetMapping(value = "/legal/privacy-policy", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> privacyPolicy() {
        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
                  <title>Privacy Policy — The Oracle's Plate</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; max-width: 820px; margin: 40px auto; padding: 0 20px; color: #1e293b; line-height: 1.6; }
                    h1, h2 { color: #0f172a; }
                    .card { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 10px; padding: 16px; margin: 16px 0; }
                  </style>
                </head>
                <body>
                  <h1>Privacy Policy — The Oracle's Plate</h1>
                  <p><strong>Effective Date:</strong> December 2026</p>
                  <p>The Oracle's Plate operates mobile applications for Buyers, Restaurant Sellers, and Delivery Partners.</p>
                  <h2>1. Data We Collect</h2>
                  <ul>
                    <li><strong>Account & Identity Data:</strong> Full name, email address, phone number, role approval records, and partner KYC details (business/vehicle/license information where applicable).</li>
                    <li><strong>Location Data:</strong> Delivery address coordinates for Buyers; foreground and active-delivery background location updates for Delivery Partners to track pickups and live deliveries.</li>
                    <li><strong>Order & Transaction Data:</strong> Cart items, order history, payment status, Razorpay gateway references (no raw card/UPI credentials stored by us), and support tickets.</li>
                    <li><strong>Device & Notification Tokens:</strong> Firebase Cloud Messaging (FCM) device tokens for transactional order and dispatch alerts.</li>
                  </ul>
                  <h2>2. How We Use Data</h2>
                  <p>We use your information to authenticate sessions, process food orders, route dispatches, verify delivery handoffs with one-time passcodes, prevent fraud, and settle payouts.</p>
                  <h2>3. Account Deletion & Retention</h2>
                  <div class="card">
                    <p>You can delete your account anytime inside the app (Profile &rarr; Delete Account) or via our public web portal at <a href="/account-deletion">/account-deletion</a>.</p>
                    <p>Upon deletion, your personal profile, saved addresses, carts, push tokens, and active sessions are erased or anonymized. Completed order invoices, tax records, and financial ledger entries are retained as required by Indian tax and accounting laws.</p>
                  </div>
                  <h2>4. Contact</h2>
                  <p>For privacy inquiries, contact support@oraclesplate.com.</p>
                </body>
                </html>
                """;
        return ResponseEntity.ok(html);
    }

    @GetMapping(value = "/legal/terms", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> termsOfService() {
        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
                  <title>Terms &amp; Conditions — The Oracle's Plate</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; max-width: 820px; margin: 40px auto; padding: 0 20px; color: #1e293b; line-height: 1.6; }
                    h1, h2 { color: #0f172a; }
                  </style>
                </head>
                <body>
                  <h1>Terms &amp; Conditions — The Oracle's Plate</h1>
                  <p><strong>Effective Date:</strong> December 2026</p>
                  <h2>1. Platform Marketplace</h2>
                  <p>The Oracle's Plate connects buyers with verified local restaurants and independent delivery partners.</p>
                  <h2>2. Orders, Payments &amp; Refunds</h2>
                  <p>Orders may be paid online via Razorpay or via Cash on Delivery (COD) where enabled. Refunds for cancelled or failed orders are processed back to the original payment method according to Razorpay settlement timelines.</p>
                  <h2>3. Partner Obligations</h2>
                  <p>Sellers and Delivery Partners must pass administrator KYC review before accepting live orders, maintain accurate menu pricing and food safety standards, and verify Buyer delivery OTPs upon handoff.</p>
                  <h2>4. Account Suspension &amp; Deletion</h2>
                  <p>Accounts involved in fraud, abusive OTP guessing, or policy violations may be suspended. Users may delete eligible accounts without active in-progress orders at <a href="/account-deletion">/account-deletion</a>.</p>
                </body>
                </html>
                """;
        return ResponseEntity.ok(html);
    }

    private String renderDeletionHtml(String statusMessage, boolean isError) {
        String banner = "";
        if (statusMessage != null && !statusMessage.isBlank()) {
            String escaped = HtmlUtils.htmlEscape(statusMessage);
            String bg = isError ? "#fef2f2" : "#ecfdf5";
            String border = isError ? "#fca5a5" : "#6ee7b7";
            String color = isError ? "#991b1b" : "#065f46";
            banner = "<div style=\"background:" + bg + ";border:1px solid " + border + ";color:" + color
                    + ";padding:12px 16px;border-radius:8px;margin-bottom:18px;\">" + escaped + "</div>";
        }
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
                  <title>Account Deletion — The Oracle's Plate</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; max-width: 680px; margin: 40px auto; padding: 0 20px; color: #1e293b; line-height: 1.6; }
                    h1, h2 { color: #0f172a; }
                    .box { background: #f8fafc; border: 1px solid #cbd5e1; border-radius: 12px; padding: 20px; margin: 18px 0; }
                    label { display: block; font-weight: 600; margin-top: 12px; }
                    input, textarea { width: 100%; box-sizing: border-box; padding: 10px; margin-top: 6px; border: 1px solid #cbd5e1; border-radius: 8px; }
                    button { margin-top: 18px; background: #dc2626; color: #ffffff; border: none; padding: 12px 18px; border-radius: 8px; font-weight: 600; cursor: pointer; }
                  </style>
                </head>
                <body>
                  <h1>Delete Your Account — The Oracle's Plate</h1>
                  <p>Applies to <strong>The Oracle's Plate (Buyer)</strong>, <strong>Oracle's Plate Seller</strong>, and <strong>Oracle's Plate Delivery</strong> apps.</p>
                  """ + banner + """
                  <div class="box">
                    <h2>In-App Deletion</h2>
                    <p>You can delete your account directly inside the app under <strong>Profile &rarr; Delete Account</strong>.</p>
                    <h2>Data Deleted vs. Retained</h2>
                    <ul>
                      <li><strong>Deleted / Anonymized Immediately:</strong> Name, email, phone number, profile image, saved delivery addresses, active carts, push notification tokens, and active login sessions.</li>
                      <li><strong>Retained for Legal &amp; Tax Compliance:</strong> Completed order invoices, payment/refund references, and financial settlement ledgers.</li>
                      <li><strong>Prerequisite:</strong> Accounts with active in-progress orders cannot be deleted until those orders are delivered or cancelled.</li>
                    </ul>
                  </div>
                  <div class="box">
                    <h2>Web Deletion Request</h2>
                    <form method="post" action="/account-deletion">
                      <label for="email">Registered Email</label>
                      <input id="email" name="email" type="email" required placeholder="you@example.com"/>
                      <label for="password">Account Password</label>
                      <input id="password" name="password" type="password" required/>
                      <label for="reason">Reason (optional)</label>
                      <textarea id="reason" name="reason" rows="3" maxlength="500" placeholder="Optional feedback"></textarea>
                      <button type="submit">Permanently Delete My Account</button>
                    </form>
                  </div>
                </body>
                </html>
                """;
    }
}
