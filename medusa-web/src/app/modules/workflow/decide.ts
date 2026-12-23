import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { ActionState } from '../../core/ui/action-state';
import { DecisionDialog, DecisionDialogData } from './decision-dialog';
import { WorkflowApi } from './workflow-api';

/**
 * Asks for the comment and records the decision. Returns whether it was recorded; when the
 * record's own checks refuse it, the reason ends up in the state's error and the task stays open.
 */
export async function decideTask(
  dialog: MatDialog,
  api: WorkflowApi,
  state: ActionState,
  taskId: string,
  data: DecisionDialogData,
): Promise<boolean> {
  const opened = dialog.open<DecisionDialog, DecisionDialogData, string>(DecisionDialog, { data });
  const comment = await firstValueFrom(opened.afterClosed());
  if (comment === undefined) {
    return false;
  }
  return state.run(async () => {
    await api.decide(taskId, data.decision, comment || null);
  });
}
