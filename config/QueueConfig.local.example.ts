/**
 * Example local configuration file for QueueConfig
 * 
 * Copy this file to QueueConfig.local.ts and fill in your actual AWS credentials.
 * The .local.ts file is gitignored and will not be committed to the repository.
 */

import { BDFQueueConfig } from '../types/BankStatement';

export const LOCAL_QUEUE_CONFIG: Partial<BDFQueueConfig> = {
  aws_iam_key: 'your-aws-access-key-id-here',
  aws_iam_secret: 'your-aws-secret-access-key-here',
  sqs_region: 'me-south-1', // Optional, defaults to me-south-1
};

