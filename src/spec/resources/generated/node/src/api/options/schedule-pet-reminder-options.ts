/**
 * Options for the schedulePetReminder operation.
 */
export interface SchedulePetReminderOptions {
  readonly channel: string;
  readonly snoozeMinutes?: number;
}
