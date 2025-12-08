import { BDFQueueConfig } from '../types/BankStatement';

/**
 * Queue configuration for bank statement processing
 * AWS credentials and SQS queue details for Recco data service
 */
export const QUEUE_CONFIG: BDFQueueConfig = {
  aws_iam_key: '',
  aws_iam_secret: '',
  sqs_region: 'me-south-1',
  queue_url:
    'https://sqs.me-south-1.amazonaws.com/692859919588/recco-data-service-stg-default',
};
