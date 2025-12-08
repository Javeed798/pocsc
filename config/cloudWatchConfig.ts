import { CloudWatchLogs } from "aws-sdk";

/**
 * Logs a message to AWS CloudWatch
 * 
 * IMPORTANT: AWS credentials should be set in config/cloudWatchConfig.local.ts
 * (which is gitignored). Create that file with your actual credentials.
 * 
 * Example config/cloudWatchConfig.local.ts:
 * export const LOCAL_CLOUDWATCH_CONFIG = {
 *   accessKeyId: 'your-access-key-id',
 *   secretAccessKey: 'your-secret-access-key',
 *   region: 'me-south-1',
 * };
 */

// Try to import local config, fallback to empty values
let localConfig: {
  accessKeyId?: string;
  secretAccessKey?: string;
  region?: string;
} = {};
try {
  // eslint-disable-next-line @typescript-eslint/no-var-requires
  const local = require('./cloudWatchConfig.local');
  localConfig = local.LOCAL_CLOUDWATCH_CONFIG || {};
} catch {
  // Local config file doesn't exist, use empty values
}

export const logCWMessage = async (
  msg: string,
  requestId: string = ""
): Promise<string> => {
  try {
    let logGroupName = 'payout-common-logs-serv2';
    const cloudWatchClient = new CloudWatchLogs({
      region: localConfig.region || 'me-south-1',
      credentials: {
        accessKeyId: localConfig.accessKeyId || '',
        secretAccessKey: localConfig.secretAccessKey || '',
      },
    });
    console.log("Logging to CloudWatch", logGroupName, "pocsc");
    await cloudWatchClient.putLogEvents({
      logGroupName: logGroupName,
      logStreamName: "pocsc",
      logEvents: [
        {
          message: `ReqId-${requestId} ${msg}`,
          timestamp: Date.now(),
        },
      ],
    });
  } catch (err) {
    // logger("Error occured while logging cloudwatch message");
    // logger(err);
  }
  return "Success";
}