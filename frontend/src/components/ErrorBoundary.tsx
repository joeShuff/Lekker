import { Trans } from "@lingui/react/macro";
import { Component } from "react";
import type { ReactNode } from "react";
import { Button, Card } from "./ui";

/**
 * Shows a message in place of whatever crashed inside it, where React would otherwise leave the
 * whole screen blank. Trying again starts when `resetKey` changes, such as on opening another page.
 */
export class ErrorBoundary extends Component<{ resetKey?: string; children: ReactNode }, { error: Error | null }> {
  state = { error: null as Error | null };

  static getDerivedStateFromError(error: Error) {
    return { error };
  }

  componentDidUpdate(before: { resetKey?: string }) {
    if (this.state.error && before.resetKey !== this.props.resetKey) this.setState({ error: null });
  }

  render() {
    if (!this.state.error) return this.props.children;
    return (
      <div className="p-4">
        <Card className="space-y-3">
          <p className="font-medium"><Trans>This page couldn't be shown</Trans></p>
          <p className="text-sm text-stone-600"><Trans>Lekker may have been updated since you opened it. Reloading gets the latest version.</Trans></p>
          <Button onClick={() => window.location.reload()}><Trans>Reload</Trans></Button>
          <p className="break-words text-xs text-stone-500">{this.state.error.message}</p>
        </Card>
      </div>
    );
  }
}
