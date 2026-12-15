import { signal } from '@angular/core';
import { errorMessage } from '../api/api-error';

/** Whether a page or dialog is waiting for the backend, and what went wrong the last time. */
export class ActionState {
  private readonly running = signal(false);
  private readonly message = signal('');

  readonly busy = this.running.asReadonly();
  readonly error = this.message.asReadonly();

  /** Runs the action and reports whether it succeeded. A failure ends up in `error`. */
  async run(action: () => Promise<void>): Promise<boolean> {
    this.running.set(true);
    this.message.set('');
    try {
      await action();
      return true;
    } catch (error) {
      this.message.set(errorMessage(error));
      return false;
    } finally {
      this.running.set(false);
    }
  }
}
