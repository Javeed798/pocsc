import { BDFQueueConfig } from '../types/BankStatement';

/**
 * Queue configuration for bank statement processing
 * AWS credentials and SQS queue details for Recco data service
 * 
 * IMPORTANT: AWS credentials should be set in config/QueueConfig.local.ts
 * (which is gitignored). Create that file with your actual credentials.
 * 
 * Example config/QueueConfig.local.ts:
 * export const LOCAL_QUEUE_CONFIG = {
 *   aws_iam_key: 'your-access-key-id',
 *   aws_iam_secret: 'your-secret-access-key',
 *   sqs_region: 'me-south-1',
 * };
 */

// Try to import local config, fallback to empty values
let localConfig: Partial<BDFQueueConfig> = {};
try {
  // eslint-disable-next-line @typescript-eslint/no-var-requires
  const local = require('./QueueConfig.local');
  localConfig = local.LOCAL_QUEUE_CONFIG || {};
} catch {
  // Local config file doesn't exist, use empty values
}

export const QUEUE_CONFIG: BDFQueueConfig = {
  aws_iam_key: localConfig.aws_iam_key || '',
  aws_iam_secret: localConfig.aws_iam_secret || '',
  sqs_region: localConfig.sqs_region || 'me-south-1',
  queue_url:
    'https://sqs.me-south-1.amazonaws.com/692859919588/recco-data-service-stg-default',
};
