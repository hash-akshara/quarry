package com.quarry.text;

/**
 * The Porter (1980) suffix-stripping stemmer, written from the published algorithm.
 * <p>
 * It removes common English suffixes in five steps ("caresses" -> "caress",
 * "relational" -> "relat", "generalization" -> "gener"). It works on the
 * "measure" m of a word: the number of vowel-consonant sequences in [C](VC)^m[V].
 * A suffix is only stripped when the remaining stem is long enough, which keeps
 * short words like "sing" from losing letters.
 * <p>
 * Input must already be lowercase. Words of length 2 or less, and words that
 * contain characters outside a-z, are returned unchanged, so numbers like
 * "1990s" or non-Latin words pass through safely.
 * <p>
 * Instances are stateless and thread-safe. Cost is O(L) per word.
 */
public final class PorterStemmer implements Stemmer {

    @Override
    public String stem(String word) {
        if (word.length() <= 2 || !isAsciiLowercase(word)) {
            return word;
        }
        Buffer b = new Buffer(word);
        b.step1ab();
        if (b.k > 0) {
            b.step1c();
            b.step2();
            b.step3();
            b.step4();
            b.step5();
        }
        return b.result();
    }

    private static boolean isAsciiLowercase(String w) {
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (c < 'a' || c > 'z') {
                return false;
            }
        }
        return true;
    }

    /**
     * Working buffer. b[0..k] is the current word; j marks the end of the stem
     * when a suffix test succeeds. Mirrors the structure of Porter's reference code.
     */
    private static final class Buffer {
        private char[] b;
        private int k;
        private int j;

        Buffer(String word) {
            b = word.toCharArray();
            k = b.length - 1;
        }

        String result() {
            return new String(b, 0, k + 1);
        }

        /** True if b[i] is a consonant. 'y' is a consonant at the start or after a vowel. */
        private boolean cons(int i) {
            switch (b[i]) {
                case 'a', 'e', 'i', 'o', 'u':
                    return false;
                case 'y':
                    return i == 0 || !cons(i - 1);
                default:
                    return true;
            }
        }

        /** The measure m of b[0..j]: number of VC sequences. */
        private int m() {
            int n = 0;
            int i = 0;
            while (true) {
                if (i > j) {
                    return n;
                }
                if (!cons(i)) {
                    break;
                }
                i++;
            }
            i++;
            while (true) {
                while (true) {
                    if (i > j) {
                        return n;
                    }
                    if (cons(i)) {
                        break;
                    }
                    i++;
                }
                i++;
                n++;
                while (true) {
                    if (i > j) {
                        return n;
                    }
                    if (!cons(i)) {
                        break;
                    }
                    i++;
                }
                i++;
            }
        }

        /** True if b[0..j] contains a vowel. */
        private boolean vowelInStem() {
            for (int i = 0; i <= j; i++) {
                if (!cons(i)) {
                    return true;
                }
            }
            return false;
        }

        /** True if b[i-1..i] is a double consonant. */
        private boolean doublec(int i) {
            return i >= 1 && b[i] == b[i - 1] && cons(i);
        }

        /** True if b[i-2..i] is consonant-vowel-consonant and the last is not w, x or y. */
        private boolean cvc(int i) {
            if (i < 2 || !cons(i) || cons(i - 1) || !cons(i - 2)) {
                return false;
            }
            char ch = b[i];
            return ch != 'w' && ch != 'x' && ch != 'y';
        }

        /** True if b[0..k] ends with s; sets j to the end of the stem. */
        private boolean ends(String s) {
            int len = s.length();
            int o = k - len + 1;
            if (o < 0) {
                return false;
            }
            for (int i = 0; i < len; i++) {
                if (b[o + i] != s.charAt(i)) {
                    return false;
                }
            }
            j = k - len;
            return true;
        }

        /** Replaces b[j+1..k] with s. */
        private void setto(String s) {
            int len = s.length();
            int needed = j + 1 + len;
            if (needed > b.length) {
                char[] nb = new char[needed];
                System.arraycopy(b, 0, nb, 0, j + 1);
                b = nb;
            }
            for (int i = 0; i < len; i++) {
                b[j + 1 + i] = s.charAt(i);
            }
            k = j + len;
        }

        private void r(String s) {
            if (m() > 0) {
                setto(s);
            }
        }

        /** Plurals and -ed / -ing. */
        void step1ab() {
            if (b[k] == 's') {
                if (ends("sses")) {
                    k -= 2;
                } else if (ends("ies")) {
                    setto("i");
                } else if (b[k - 1] != 's') {
                    k--;
                }
            }
            if (ends("eed")) {
                if (m() > 0) {
                    k--;
                }
            } else if ((ends("ed") || ends("ing")) && vowelInStem()) {
                k = j;
                if (ends("at")) {
                    setto("ate");
                } else if (ends("bl")) {
                    setto("ble");
                } else if (ends("iz")) {
                    setto("ize");
                } else if (doublec(k)) {
                    k--;
                    char ch = b[k];
                    if (ch == 'l' || ch == 's' || ch == 'z') {
                        k++;
                    }
                } else if (m() == 1 && cvc(k)) {
                    setto("e");
                }
            }
        }

        /** Terminal y -> i when there is another vowel in the stem. */
        void step1c() {
            if (ends("y") && vowelInStem()) {
                b[k] = 'i';
            }
        }

        /** Double suffixes -> single ones, e.g. -ization -> -ize. Requires m > 0. */
        void step2() {
            if (k == 0) {
                return;
            }
            switch (b[k - 1]) {
                case 'a' -> {
                    if (ends("ational")) r("ate");
                    else if (ends("tional")) r("tion");
                }
                case 'c' -> {
                    if (ends("enci")) r("ence");
                    else if (ends("anci")) r("ance");
                }
                case 'e' -> {
                    if (ends("izer")) r("ize");
                }
                case 'l' -> {
                    if (ends("bli")) r("ble");
                    else if (ends("alli")) r("al");
                    else if (ends("entli")) r("ent");
                    else if (ends("eli")) r("e");
                    else if (ends("ousli")) r("ous");
                }
                case 'o' -> {
                    if (ends("ization")) r("ize");
                    else if (ends("ation")) r("ate");
                    else if (ends("ator")) r("ate");
                }
                case 's' -> {
                    if (ends("alism")) r("al");
                    else if (ends("iveness")) r("ive");
                    else if (ends("fulness")) r("ful");
                    else if (ends("ousness")) r("ous");
                }
                case 't' -> {
                    if (ends("aliti")) r("al");
                    else if (ends("iviti")) r("ive");
                    else if (ends("biliti")) r("ble");
                }
                case 'g' -> {
                    if (ends("logi")) r("log");
                }
                default -> {
                }
            }
        }

        /** -ic-, -full, -ness etc. Requires m > 0. */
        void step3() {
            switch (b[k]) {
                case 'e' -> {
                    if (ends("icate")) r("ic");
                    else if (ends("ative")) r("");
                    else if (ends("alize")) r("al");
                }
                case 'i' -> {
                    if (ends("iciti")) r("ic");
                }
                case 'l' -> {
                    if (ends("ical")) r("ic");
                    else if (ends("ful")) r("");
                }
                case 's' -> {
                    if (ends("ness")) r("");
                }
                default -> {
                }
            }
        }

        /** Strips -ant, -ence etc. when m > 1. */
        void step4() {
            if (k == 0) {
                return;
            }
            boolean matched = switch (b[k - 1]) {
                case 'a' -> ends("al");
                case 'c' -> ends("ance") || ends("ence");
                case 'e' -> ends("er");
                case 'i' -> ends("ic");
                case 'l' -> ends("able") || ends("ible");
                case 'n' -> ends("ant") || ends("ement") || ends("ment") || ends("ent");
                case 'o' -> (ends("ion") && j >= 0 && (b[j] == 's' || b[j] == 't')) || ends("ou");
                case 's' -> ends("ism");
                case 't' -> ends("ate") || ends("iti");
                case 'u' -> ends("ous");
                case 'v' -> ends("ive");
                case 'z' -> ends("ize");
                default -> false;
            };
            if (matched && m() > 1) {
                k = j;
            }
        }

        /** Removes a final -e when m > 1 (or m == 1 and not cvc), and -ll -> -l when m > 1. */
        void step5() {
            j = k;
            if (b[k] == 'e') {
                int a = m();
                if (a > 1 || (a == 1 && !cvc(k - 1))) {
                    k--;
                }
            }
            if (b[k] == 'l' && doublec(k) && m() > 1) {
                k--;
            }
        }
    }
}
