"use client";
import Link from "next/link";
import Image from "next/image";
import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { Eye, EyeOff, LoaderCircle } from "lucide-react";
import { useAuth } from "@/lib/auth-context";
import SiteShell from "./site-shell";
export default function AuthForm({ register = false }: { register?: boolean }) {
  const auth = useAuth();
  const router = useRouter();
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    if (register && !name.trim()) {
      setError("Please enter your name.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      if (register) await auth.register(email.trim(), password, name.trim());
      else await auth.login(email.trim(), password);
      router.push("/dashboard");
    } catch (err) {
      setError(
        err instanceof TypeError
          ? "We couldn’t reach the sign-in service. Please try again, or explore the demo below."
          : err instanceof Error
            ? err.message
            : "Something went wrong. Please try again.",
      );
    } finally {
      setBusy(false);
    }
  }
  return (
    <SiteShell>
      <main id="main-content" className="auth-layout container">
        <aside className="auth-art">
          <p className="eyebrow">A WARDROBE THAT FEELS LIKE YOU</p>
          <h2>
            Your next favourite
            <br />
            look starts here.
          </h2>
          <Image
            src="/images/clothes-2.png"
            alt="Illustrated denim jacket, top, shorts, sneakers, and tote bag"
            width={768}
            height={768}
            priority
          />
        </aside>
        <section className="auth-panel">
          <p className="eyebrow">YOUR PERSONAL STYLE SPACE</p>
          <h1>{register ? "Create your account" : "Welcome back."}</h1>
          <p className="muted">
            {register
              ? "A little inspiration. A style that’s all yours."
              : "Let’s find something you’ll love wearing."}
          </p>
          <form onSubmit={submit} aria-busy={busy}>
            {register && (
              <div className="field">
                <label htmlFor="display-name">Your name</label>
                <input
                  id="display-name"
                  name="name"
                  autoComplete="name"
                  maxLength={100}
                  required
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
              </div>
            )}
            <div className="field">
              <label htmlFor="email">Email address</label>
              <input
                id="email"
                name="email"
                type="email"
                autoComplete="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="password">Password</label>
              <div className="password-input">
                <input
                  id="password"
                  name="password"
                  type={show ? "text" : "password"}
                  autoComplete={register ? "new-password" : "current-password"}
                  minLength={register ? 8 : undefined}
                  maxLength={register ? 72 : undefined}
                  required
                  value={password}
                  aria-describedby={register ? "password-help" : undefined}
                  onChange={(e) => setPassword(e.target.value)}
                />
                <button
                  type="button"
                  className="icon-button"
                  aria-label={show ? "Hide password" : "Show password"}
                  aria-pressed={show}
                  onClick={() => setShow(!show)}
                >
                  {show ? <EyeOff size={19} /> : <Eye size={19} />}
                </button>
              </div>
              {register && (
                <p id="password-help" className="field-help">
                  Use 8–72 characters.
                </p>
              )}
            </div>
            {error && (
              <p className="error-message" role="alert">
                {error}
              </p>
            )}
            <button type="submit" className="button full-width" disabled={busy}>
              {busy && <LoaderCircle size={18} className="spin" />}
              {busy
                ? "Please wait…"
                : register
                  ? "Create account"
                  : "Let’s get started"}
            </button>
          </form>
          <p className="auth-switch">
            {register ? "Already have an account?" : "New around here?"}{" "}
            <Link href={register ? "/login" : "/register"}>
              {register ? "Log in here" : "Register here"}
            </Link>
          </p>
          <div className="demo-entry">
            <p>Just looking around?</p>
            <button
              className="button button-secondary full-width"
              disabled={busy}
              onClick={() => {
                try {
                  auth.startDemo();
                  router.push("/dashboard");
                } catch (e) {
                  setError((e as Error).message);
                }
              }}
            >
              Try the demo
            </button>
            <p className="field-help">
              No account needed. Demo outfits stay in this browser.
            </p>
          </div>
        </section>
      </main>
    </SiteShell>
  );
}
