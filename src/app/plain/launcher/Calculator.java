package app.plain.launcher;

import java.math.BigDecimal;
import java.math.MathContext;

/** Works out sums typed into search, such as 12*3.5 or (2+3)^2. */
class Calculator {

    private final String text;
    private int at;

    private Calculator(String text) {
        this.text = text;
    }

    /** The answer, or null when the text isn't a complete sum. */
    static String solve(String typed) {
        String text = typed.replace(" ", "").replace('×', '*').replace('x', '*')
                .replace('÷', '/').replace('−', '-').replace(',', '.');
        if (!text.matches("[0-9.+\\-*/%^()]+") || !text.matches(".*[0-9)][+\\-*/%^].*")) return null;
        try {
            Calculator sum = new Calculator(text);
            double answer = sum.add();
            if (sum.at != text.length() || Double.isNaN(answer) || Double.isInfinite(answer)) return null;
            if (answer == 0) return "0";
            BigDecimal rounded = new BigDecimal(answer).round(new MathContext(12)).stripTrailingZeros();
            boolean huge = Math.abs(answer) >= 1e15 || Math.abs(answer) < 1e-9;
            return huge ? rounded.toString() : rounded.toPlainString();
        } catch (RuntimeException e) {
            return null; // unfinished, such as "12*"
        }
    }

    private double add() {
        double value = multiply();
        while (true) {
            if (take('+')) value += multiply();
            else if (take('-')) value -= multiply();
            else return value;
        }
    }

    private double multiply() {
        double value = sign();
        while (true) {
            if (take('*')) value *= sign();
            else if (take('/')) value /= sign();
            else return value;
        }
    }

    private double sign() {
        if (take('-')) return -sign();
        if (take('+')) return sign();
        double value = part();
        return take('^') ? Math.pow(value, sign()) : value;
    }

    private double part() {
        double value;
        if (take('(')) {
            value = add();
            if (!take(')')) throw new IllegalArgumentException();
        } else {
            int start = at;
            while (at < text.length() && (Character.isDigit(text.charAt(at)) || text.charAt(at) == '.')) at++;
            value = Double.parseDouble(text.substring(start, at));
        }
        while (take('%')) value /= 100;
        return value;
    }

    private boolean take(char c) {
        if (at >= text.length() || text.charAt(at) != c) return false;
        at++;
        return true;
    }
}
