import { BDFQueueConfig } from '../types/BankStatement';

/**
 * Queue configuration for bank statement processing
 * AWS credentials and SQS queue details for Recco data service
 */
export const QUEUE_CONFIG: BDFQueueConfig = {
  aws_iam_key: '',
  aws_iam_secret: '',
  sqs_region: '',
  queue_url:
    '',
};
