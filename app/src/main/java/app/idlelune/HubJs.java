package app.idlelune;

/**
 * Utilidades de JavaScript para a bridge do Hub. Sem dependencias Android para ser testavel em JVM.
 */
final class HubJs {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private HubJs() {
    }

    /**
     * Literal JS string (aspas duplas) seguro: escapa barra invertida, aspas, quebras de linha,
     * tab, controles abaixo de 0x20, U+2028 e U+2029. Usado para embutir JSON em evaluateJavascript.
     * null vira "null".
     */
    static String stringLiteral(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\u2028':
                    sb.append("\\u2028");
                    break;
                case '\u2029':
                    sb.append("\\u2029");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append("\\u00").append(HEX[(c >> 4) & 0xF]).append(HEX[c & 0xF]);
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
