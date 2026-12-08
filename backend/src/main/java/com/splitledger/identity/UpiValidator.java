package com.splitledger.identity;

import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class UpiValidator {

    private static final Pattern USER_ID_PATTERN = Pattern.compile("^[a-z0-9._@-]{3,80}$");
    private static final Pattern UPI_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$");

    private static final Set<String> KNOWN_HANDLES = Set.of(
            "okaxis", "okicici", "okhdfcbank", "oksbi",
            "ybl", "ibl", "axl",
            "paytm", "ptyes", "ptaxis", "pthdfc", "ptsbi",
            "upi", "apl", "rapl", "yapl",
            "axis", "axisbank", "icici", "sbi", "hdfcbank", "kotak",
            "fam", "slice", "jupiteraxis", "naviaxis", "superyes", "pingpay",
            "bob", "pnb", "canarabank", "indus", "idbi", "federal", "yesbank",
            "rbl", "barodampay", "airtel", "jio", "freecharge", "ikwik",
            "waaxis", "wahdfcbank", "waicici", "wasbi", "postbank",
            "kvb", "ubi", "unionbank", "cbi", "indianbank", "sib",
            "dbs", "hsbc", "citi", "sc", "bandhan", "au", "equitas", "fi"
    );

    private UpiValidator() {}

    public static String normalizeUserId(String raw) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User ID is required.");
        }
        String cleaned = raw.trim().toLowerCase();
        if (cleaned.startsWith("@")) {
            cleaned = cleaned.substring(1);
        }
        if (!USER_ID_PATTERN.matcher(cleaned).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "User ID must be 3-80 characters using letters, numbers, dots, underscores, or hyphens.");
        }
        return cleaned;
    }

    public static String validateUpiOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim().toLowerCase();
        if (!UPI_PATTERN.matcher(cleaned).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid UPI ID format. Use a valid UPI ID like name@okaxis or name@ybl.");
        }
        String handle = cleaned.substring(cleaned.indexOf('@') + 1);
        if (!KNOWN_HANDLES.contains(handle)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unrecognized UPI bank handle '@" + handle + "'. Use a valid Indian UPI handle (e.g. @okaxis, @ybl, @okicici, @oksbi, @paytm).");
        }
        return cleaned;
    }
}
