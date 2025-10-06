import { CloudWatchLogs } from "aws-sdk";

export const logCWMessage = async (
  msg: string,
  requestId: string = ""
): Promise<string> => {
  try {
    let logGroupName = 'payout-common-logs-serv2';
    const cloudWatchClient = new CloudWatchLogs({
      region: 'me-south-1',
      credentials: {
        accessKeyId: '',
        secretAccessKey: '',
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