import { cn } from "@/lib/utils";
import { Component, Suspense, type ReactNode } from "react";

type LazySectionProps = { className?: string; children: ReactNode };

// Card-shaped placeholder while a lazy section loads. If its chunk can't be
// fetched the placeholder stays, and the rest of the app keeps working.
export class LazySection extends Component<
  LazySectionProps,
  { failed: boolean }
> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    const { className, children } = this.props;
    const placeholder = (
      <div
        className={cn(
          "h-full w-full rounded-xl border border-border bg-card",
          className,
        )}
      />
    );
    if (this.state.failed) return placeholder;
    return <Suspense fallback={placeholder}>{children}</Suspense>;
  }
}
