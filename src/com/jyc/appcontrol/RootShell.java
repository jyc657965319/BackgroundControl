package com.jyc.appcontrol;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/** 通过 su 执行命令的小封装。 */
final class RootShell {

    static final class Result {
        final int code;
        final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out == null ? "" : out;
        }

        boolean ok() {
            return code == 0;
        }

        String summary() {
            String s = out.trim();
            if (s.isEmpty()) return "exit=" + code;
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(0, nl);
            if (s.length() > 140) s = s.substring(0, 140) + "…";
            return s;
        }

        boolean errorish() {
            if (code != 0) return true;
            String s = out.toLowerCase();
            return s.contains("error") || s.contains("exception") || s.contains("denied")
                    || s.contains("unknown operation") || s.contains("unknown package");
        }
    }

    static Result run(String cmd) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", cmd)
                    .redirectErrorStream(true)
                    .start();
            try {
                p.getOutputStream().close();
            } catch (Throwable ignored) {
            }

            final Process proc = p;
            final StringBuffer sb = new StringBuffer();
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(proc.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                } catch (Throwable ignored) {
                }
            }, "su-reader");
            reader.setDaemon(true);
            reader.start();

            boolean finished = p.waitFor(25, TimeUnit.SECONDS);
            if (!finished) {
                try {
                    p.destroyForcibly();
                } catch (Throwable ignored) {
                }
                try {
                    reader.join(800);
                } catch (Throwable ignored) {
                }
                return new Result(-2, "命令执行超时（25 秒）");
            }
            try {
                reader.join(1500);
            } catch (Throwable ignored) {
            }
            return new Result(p.exitValue(), sb.toString());
        } catch (Throwable t) {
            if (p != null) {
                try {
                    p.destroyForcibly();
                } catch (Throwable ignored) {
                }
            }
            return new Result(-1, t.toString());
        }
    }

    /** 给 shell 参数加单引号，防止组件名里的 $ 等字符被展开。 */
    static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private RootShell() {
    }
}