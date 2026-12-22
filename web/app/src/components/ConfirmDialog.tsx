import { useCallback, useState, type ReactNode } from 'react';
import { Dialog, DialogButton } from './Dialog';

export interface ConfirmDialogProps {
  title: string;
  /** The explanation: text, or paragraphs. */
  children: ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  /** Offers "Don't show this again" (or this label). */
  dontShowAgain?: boolean | string;
  onConfirm: (dontShowAgain: boolean) => void;
  /** Cancel, Escape, or a click outside the card. */
  onCancel: () => void;
}

/** A question before an action: a Dialog with an explanation and two buttons. */
export function ConfirmDialog({
  title,
  children,
  confirmLabel,
  cancelLabel = 'Cancel',
  dontShowAgain,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  const [skipNextTime, setSkipNextTime] = useState(false);
  return (
    <Dialog
      role="alertdialog"
      title={title}
      description={children}
      onClose={onCancel}
      actions={
        <>
          <DialogButton onClick={onCancel}>{cancelLabel}</DialogButton>
          <DialogButton tone="primary" onClick={() => onConfirm(skipNextTime)} autoFocus>
            {confirmLabel}
          </DialogButton>
        </>
      }
    >
      {dontShowAgain && (
        <label className="flex cursor-pointer items-center gap-2.5 type-callout text-secondary">
          <input type="checkbox" className="size-4 accent-key" checked={skipNextTime} onChange={(e) => setSkipNextTime(e.currentTarget.checked)} />
          {typeof dontShowAgain === 'string' ? dontShowAgain : 'Don’t show this again'}
        </label>
      )}
    </Dialog>
  );
}

/** A ConfirmDialog in front of an action until the user ticks "Don't show this again". */
export function useRememberedConfirm(
  storageKey: string,
  action: () => void,
  dialog: Omit<ConfirmDialogProps, 'dontShowAgain' | 'onConfirm' | 'onCancel'>,
): { ask: () => void; dialog: ReactNode } {
  const [open, setOpen] = useState(false);

  const ask = useCallback(() => {
    if (readFlag(storageKey)) action();
    else setOpen(true);
  }, [storageKey, action]);

  const element = open ? (
    <ConfirmDialog
      {...dialog}
      dontShowAgain
      onCancel={() => setOpen(false)}
      onConfirm={(skipNextTime) => {
        if (skipNextTime) writeFlag(storageKey);
        setOpen(false);
        action();
      }}
    />
  ) : null;

  return { ask, dialog: element };
}

function readFlag(key: string): boolean {
  try {
    return localStorage.getItem(key) === 'dismissed';
  } catch {
    return false;
  }
}

function writeFlag(key: string): void {
  try {
    localStorage.setItem(key, 'dismissed');
  } catch {
  }
}
