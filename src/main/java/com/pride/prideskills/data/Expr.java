package com.pride.prideskills.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tiny math/logic expression compiler used by skill packs ("min(level ^ 1.432 + 10, 200)", "!silk_touch & is_ore").
 * Operators (low to high): | || , & && , == != < <= > >= , + - , * / % , unary - + ! , ^ (right assoc).
 * Booleans are numbers (0 = false). Unknown variables read as 0.
 */
public final class Expr {
    public interface Node { double eval(Map<String, Double> v); }

    private final String s;
    private int p;

    private Expr(String s) { this.s = s; }

    public static Node compile(String src) {
        Expr e = new Expr(src == null ? "0" : src);
        Node n = e.or();
        e.ws();
        if (e.p < e.s.length()) throw new IllegalArgumentException("unexpected '" + e.s.charAt(e.p) + "' at " + e.p + " in: " + src);
        return n;
    }

    /** compile, but never throw: a broken expression becomes a constant 0 and is reported once */
    public static Node safe(String src, String where) {
        try { return compile(src); } catch (Exception ex) {
            com.pride.prideskills.PrideSkills.LOG.warn("[PrideSkills] bad expression in {}: {} ({})", where, src, ex.getMessage());
            return v -> 0;
        }
    }

    static boolean t(double d) { return d != 0 && !Double.isNaN(d); }

    private void ws() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; }

    private boolean eat(String tok) {
        ws();
        if (s.startsWith(tok, p)) { p += tok.length(); return true; }
        return false;
    }

    private Node or() {
        Node l = and();
        while (true) {
            if (eat("||") || eat("|")) { Node a = l, b = and(); l = v -> t(a.eval(v)) || t(b.eval(v)) ? 1 : 0; }
            else return l;
        }
    }

    private Node and() {
        Node l = cmp();
        while (true) {
            if (eat("&&") || eat("&")) { Node a = l, b = cmp(); l = v -> t(a.eval(v)) && t(b.eval(v)) ? 1 : 0; }
            else return l;
        }
    }

    private Node cmp() {
        Node l = add();
        while (true) {
            Node a = l;
            if (eat("==")) { Node b = add(); l = v -> a.eval(v) == b.eval(v) ? 1 : 0; }
            else if (eat("!=")) { Node b = add(); l = v -> a.eval(v) != b.eval(v) ? 1 : 0; }
            else if (eat("<=")) { Node b = add(); l = v -> a.eval(v) <= b.eval(v) ? 1 : 0; }
            else if (eat(">=")) { Node b = add(); l = v -> a.eval(v) >= b.eval(v) ? 1 : 0; }
            else if (eat("<")) { Node b = add(); l = v -> a.eval(v) < b.eval(v) ? 1 : 0; }
            else if (eat(">")) { Node b = add(); l = v -> a.eval(v) > b.eval(v) ? 1 : 0; }
            else if (peekSingleEq()) { p++; Node b = add(); l = v -> a.eval(v) == b.eval(v) ? 1 : 0; }
            else return l;
        }
    }

    private boolean peekSingleEq() { ws(); return p < s.length() && s.charAt(p) == '='; }

    private Node add() {
        Node l = mul();
        while (true) {
            Node a = l;
            if (eat("+")) { Node b = mul(); l = v -> a.eval(v) + b.eval(v); }
            else if (eat("-")) { Node b = mul(); l = v -> a.eval(v) - b.eval(v); }
            else return l;
        }
    }

    private Node mul() {
        Node l = unary();
        while (true) {
            Node a = l;
            if (eat("*")) { Node b = unary(); l = v -> a.eval(v) * b.eval(v); }
            else if (eat("/")) { Node b = unary(); l = v -> { double d = b.eval(v); return d == 0 ? 0 : a.eval(v) / d; }; }
            else if (eat("%")) { Node b = unary(); l = v -> { double d = b.eval(v); return d == 0 ? 0 : a.eval(v) % d; }; }
            else return l;
        }
    }

    private Node unary() {
        ws();
        if (p < s.length() && s.charAt(p) == '!' && !s.startsWith("!=", p)) { p++; Node a = unary(); return v -> t(a.eval(v)) ? 0 : 1; }
        if (eat("-")) { Node a = unary(); return v -> -a.eval(v); }
        if (eat("+")) return unary();
        return pow();
    }

    private Node pow() {
        Node base = atom();
        if (eat("^")) { Node e = unary(); return v -> Math.pow(base.eval(v), e.eval(v)); }
        return base;
    }

    private Node atom() {
        ws();
        if (p >= s.length()) throw new IllegalArgumentException("unexpected end");
        char c = s.charAt(p);
        if (c == '(') { p++; Node n = or(); if (!eat(")")) throw new IllegalArgumentException("missing )"); return n; }
        if (Character.isDigit(c) || c == '.') {
            int st = p;
            while (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '.')) p++;
            if (p < s.length() && (s.charAt(p) == 'e' || s.charAt(p) == 'E')) {
                p++;
                if (p < s.length() && (s.charAt(p) == '-' || s.charAt(p) == '+')) p++;
                while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
            }
            double d = Double.parseDouble(s.substring(st, p));
            return v -> d;
        }
        if (Character.isLetter(c) || c == '_') {
            int st = p;
            while (p < s.length() && (Character.isLetterOrDigit(s.charAt(p)) || "_.:".indexOf(s.charAt(p)) >= 0)) p++;
            String id = s.substring(st, p);
            if (eat("(")) {
                List<Node> args = new ArrayList<>();
                if (!eat(")")) {
                    do { args.add(or()); } while (eat(","));
                    if (!eat(")")) throw new IllegalArgumentException("missing ) after args of " + id);
                }
                return fn(id.toLowerCase(), args.toArray(new Node[0]));
            }
            switch (id) {
                case "true": return v -> 1;
                case "false": return v -> 0;
                case "pi": case "PI": return v -> Math.PI;
                case "e": return v -> Math.E;
                default: return v -> { Double d = v.get(id); return d == null ? 0 : d; };
            }
        }
        throw new IllegalArgumentException("unexpected '" + c + "'");
    }

    private static Node fn(String name, Node[] a) {
        switch (name) {
            case "min": return v -> { double m = Double.POSITIVE_INFINITY; for (Node n : a) m = Math.min(m, n.eval(v)); return a.length == 0 ? 0 : m; };
            case "max": return v -> { double m = Double.NEGATIVE_INFINITY; for (Node n : a) m = Math.max(m, n.eval(v)); return a.length == 0 ? 0 : m; };
            case "abs": return v -> Math.abs(arg(a, 0, v));
            case "sqrt": return v -> Math.sqrt(Math.max(0, arg(a, 0, v)));
            case "cbrt": return v -> Math.cbrt(arg(a, 0, v));
            case "floor": return v -> Math.floor(arg(a, 0, v));
            case "ceil": return v -> Math.ceil(arg(a, 0, v));
            case "round": return v -> Math.round(arg(a, 0, v));
            case "ln": case "log": return v -> { double x = arg(a, 0, v); return x <= 0 ? 0 : Math.log(x); };
            case "log10": return v -> { double x = arg(a, 0, v); return x <= 0 ? 0 : Math.log10(x); };
            case "log2": return v -> { double x = arg(a, 0, v); return x <= 0 ? 0 : Math.log(x) / Math.log(2); };
            case "exp": return v -> Math.exp(arg(a, 0, v));
            case "pow": return v -> Math.pow(arg(a, 0, v), arg(a, 1, v));
            case "sin": return v -> Math.sin(arg(a, 0, v));
            case "cos": return v -> Math.cos(arg(a, 0, v));
            case "tan": return v -> Math.tan(arg(a, 0, v));
            case "sign": case "signum": return v -> Math.signum(arg(a, 0, v));
            case "clamp": return v -> Math.max(arg(a, 1, v), Math.min(arg(a, 2, v), arg(a, 0, v)));
            case "lerp": return v -> { double x = arg(a, 2, v); return arg(a, 0, v) + (arg(a, 1, v) - arg(a, 0, v)) * x; };
            default: throw new IllegalArgumentException("unknown function " + name);
        }
    }

    private static double arg(Node[] a, int i, Map<String, Double> v) { return i < a.length ? a[i].eval(v) : 0; }

    /** self-check, run with: java -cp build/classes/java/main com.pride.prideskills.data.Expr */
    public static void main(String[] x) {
        java.util.HashMap<String, Double> v = new java.util.HashMap<>();
        v.put("level", 3.0); v.put("silk_touch", 0.0); v.put("is_ore", 1.0);
        check(compile("min(level ^ 2 + 10, 200)").eval(v), 19);
        check(compile("!silk_touch & is_ore").eval(v), 1);
        check(compile("-2^2").eval(v), -4);
        check(compile("2^3^2").eval(v), 512);
        check(compile("(10 + max(0, level - 10)) * 10").eval(v), 100);
        check(compile("level >= 3 && level != 4").eval(v), 1);
        check(compile("dropped_xp + max_health / 20").eval(v), 0);
        check(compile("1e2 / 4").eval(v), 25);
        System.out.println("Expr OK");
    }

    private static void check(double got, double want) {
        if (Math.abs(got - want) > 1e-9) throw new AssertionError("got " + got + " want " + want);
    }
}
