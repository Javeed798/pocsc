/**
 * Example local configuration file for CloudWatch
 * 
 * Copy this file to cloudWatchConfig.local.ts and fill in your actual AWS credentials.
 * The .local.ts file is gitignored and will not be committed to the repository.
 */

export const LOCAL_CLOUDWATCH_CONFIG = {
  accessKeyId: 'your-aws-access-key-id-here',
  secretAccessKey: 'your-aws-secret-access-key-here',
  region: 'me-south-1', // Optional, defaults to me-south-1
};

