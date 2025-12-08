// import { IEventQueueData, BDFQueueConfig, ICreateBankStatementListRequest } from '../types/BankStatement';
// import { QUEUE_CONFIG } from '../config/QueueConfig';
// import { SQSClient, SendMessageCommand } from '@aws-sdk/client-sqs';

// // Global variables to store configuration and client
// let queueConfig: BDFQueueConfig = QUEUE_CONFIG;
// let sqsClient: SQSClient;

// /**
//  * Create AWS SQS client with credentials
//  */
// function createSQSClient(): SQSClient {
//   console.log('[Queue] Creating SQS client for region:', queueConfig.sqs_region);
//   return new SQSClient({
//     region: queueConfig.sqs_region,
//     credentials: {
//       accessKeyId: queueConfig.aws_iam_key,
//       secretAccessKey: queueConfig.aws_iam_secret,
//     },
//   });
// }

// /**
//  * Initialize the SQS client
//  */
// function initializeQueueService(): void {
//   console.log('[Queue] Initializing queue service');
//   sqsClient = createSQSClient();
// }

// /**
//  * Post bank statement data to queue in chunks
//  */
// export async function postStatementData(statementItem: ICreateBankStatementListRequest): Promise<void> {
//   const chunkSize = 100;
//   try {
//     // Initialize client if not already done
//     if (!sqsClient) {
//       initializeQueueService();
//     }

//     // Calculate total transactions and chunks
//     const totalTransactions = statementItem.transaction_entries.length;
//     const totalChunks = Math.ceil(totalTransactions / chunkSize);
//     console.log('[Queue] Prepare send', { totalTransactions, totalChunks, chunkSize });
//     // Track the cumulative transactions sent
//     let transactionsSent = 0;

//     for (let i = 0; i < statementItem.transaction_entries.length; i += chunkSize) {
//       const chunk = statementItem.transaction_entries.slice(i, i + chunkSize);
//       const currentChunkSize = chunk.length; // This might be less than chunkSize for the last chunk

//       const splitReq = {
//         ...statementItem,
//         transaction_entries: chunk,
//         instance_name: `chunk_${Math.floor(i / chunkSize) + 1}`,
//       };

//       const postFetchEvent: IEventQueueData = {
//         event_name: "PostStatementData",
//         data: JSON.stringify(splitReq),
//         timestamp: new Date().toString(),
//       };
//       console.log('[Queue] Posting chunk', { chunk: Math.floor(i / chunkSize) + 1, of: totalChunks, txns: currentChunkSize });
//       await postEventToQueue(postFetchEvent);
//       // Update the cumulative count of transactions sent
//       transactionsSent += currentChunkSize;
//       console.log('[Queue] Progress', { transactionsSent, totalTransactions });
//     }
//     console.log('[Queue] All transactions posted successfully');
//   } catch (error) {
//     console.error("[Queue] Error posting statement data to queue:", error);
//     throw error;
//   }
// }

// /**
//  * Post event to AWS SQS queue using AWS SDK
//  */
// async function postEventToQueue(event: IEventQueueData): Promise<any> {
//   try {
//     const command = new SendMessageCommand({
//       QueueUrl: queueConfig.queue_url,
//       MessageBody: JSON.stringify(event),
//       MessageAttributes: {
//         EventName: {
//           DataType: 'String',
//           StringValue: event.event_name,
//         },
//         Timestamp: {
//           DataType: 'String',
//           StringValue: event.timestamp,
//         },
//       },
//     });

//     const response = await sqsClient.send(command);
//     console.log('[Queue] Message sent to SQS', { messageId: response.MessageId });
//     return response;
//   } catch (error) {
//     console.error('[Queue] Error posting to SQS queue:', error);
//     throw error;
//   }
// }

// /**
//  * Test SQS connection
//  */
// export async function testConnection(): Promise<boolean> {
//   try {
//     // Initialize client if not already done
//     if (!sqsClient) {
//       initializeQueueService();
//     }

//     const testEvent: IEventQueueData = {
//       event_name: "PostStatementData",
//       data: JSON.stringify({ test: true }),
//       timestamp: new Date().toString(),
//     };

//     await postEventToQueue(testEvent);
//     console.log('SQS connection test successful');
//     return true;
//   } catch (error) {
//     console.error('SQS connection test failed:', error);
//     return false;
//   }
// }

// React Native polyfills required by uuid/AWS SDK (crypto, URL)
import 'react-native-get-random-values';
import 'react-native-url-polyfill/auto';

import {
  IEventQueueData,
  BDFQueueConfig,
  ICreateBankStatementListRequest,
} from '../types/BankStatement';
import { QUEUE_CONFIG } from '../config/QueueConfig';
import { SQSClient, SendMessageCommand } from '@aws-sdk/client-sqs';

// Global variables to store configuration and client
let queueConfig: BDFQueueConfig = QUEUE_CONFIG;
let sqsClient: SQSClient | null = null;

/**
 * Create AWS SQS client with credentials
 */
function createSQSClient(): SQSClient {
  console.log(
    '[Queue] Creating SQS client for region:',
    queueConfig.sqs_region,
  );

  if (!queueConfig.aws_iam_key || !queueConfig.aws_iam_secret) {
    throw new Error('AWS credentials not configured');
  }

  if (!queueConfig.queue_url) {
    throw new Error('Queue URL not configured');
  }

  let sqsClient = new SQSClient({
    region: queueConfig.sqs_region,
    credentials: {
      accessKeyId: queueConfig.aws_iam_key,
      secretAccessKey: queueConfig.aws_iam_secret,
    },
    maxAttempts: 3, // SDK will retry failed requests
  });
  console.log('[Queue] SQS client created successfully', sqsClient);
  return sqsClient;
}

/**
 * Initialize the SQS client  
 */
function initializeQueueService(): void {
  console.log('[Queue] Initializing queue service');
  try {
    sqsClient = createSQSClient();
    console.log('[Queue] SQS client initialized successfully');
  } catch (error) {
    console.error('[Queue] Failed to initialize SQS client:', error);
    throw error;
  }
}

/**
 * Ensure SQS client is initialized
 */
function ensureClient(): SQSClient {
  if (!sqsClient) {
    console.log('[Queue] Client not initialized, initializing now...');
    initializeQueueService();
  }
  if (!sqsClient) {
    throw new Error('Failed to initialize SQS client');
  }
  return sqsClient;
}

/**
 * Sleep helper for delays between retries
 */
function sleep(ms: number): Promise<void> {
  return new Promise(resolve => setTimeout(resolve, ms));
}

/**
 * Post bank statement data to queue in chunks
 */
export async function postStatementData(
  statementItem: ICreateBankStatementListRequest,
): Promise<void> {
  const chunkSize = 100;
  const maxRetries = 3;

  try {
    // Ensure client is initialized
    ensureClient();

    // Validate input
    if (
      !statementItem.transaction_entries ||
      statementItem.transaction_entries.length === 0
    ) {
      console.warn('[Queue] No transactions to send');
      return;
    }

    // Calculate total transactions and chunks
    const totalTransactions = statementItem.transaction_entries.length;
    const totalChunks = Math.ceil(totalTransactions / chunkSize);

    console.log('[Queue] Starting batch send', {
      totalTransactions,
      totalChunks,
      chunkSize,
      accountName: statementItem.account_name,
      bankName: statementItem.bank_name,
    });

    // Track progress and failures
    let transactionsSent = 0;
    const failedChunks: number[] = [];

    // Process each chunk
    for (
      let i = 0;
      i < statementItem.transaction_entries.length;
      i += chunkSize
    ) {
      const chunk = statementItem.transaction_entries.slice(i, i + chunkSize);
      const currentChunkSize = chunk.length;
      const chunkNumber = Math.floor(i / chunkSize) + 1;

      const splitReq = {
        ...statementItem,
        transaction_entries: chunk,
        instance_name: `chunk_${chunkNumber}_of_${totalChunks}`,
      };

      const postFetchEvent: IEventQueueData = {
        event_name: 'PostStatementData',
        data: JSON.stringify(splitReq),
        timestamp: new Date().toISOString(),
      };

      console.log('[Queue] ========== CHUNK PREPARATION ==========');
      console.log('[Queue] Chunk:', chunkNumber, 'of', totalChunks);
      console.log('[Queue] Transactions in chunk:', currentChunkSize);
      console.log('[Queue] Transaction range:', i + 1, 'to', i + currentChunkSize);
      console.log('[Queue] Event Name:', postFetchEvent.event_name);
      console.log('[Queue] Data Length:', postFetchEvent.data?.length || 0);
      console.log('[Queue] Data Preview (first 300 chars):', postFetchEvent.data?.substring(0, 300));
      console.log('[Queue] ===========================================');

      // Retry logic for this chunk
      let success = false;
      let lastError: Error | null = null;

      for (let attempt = 1; attempt <= maxRetries; attempt++) {
        try {
          await postEventToQueue(postFetchEvent);
          success = true;
          transactionsSent += currentChunkSize;

          console.log('[Queue] Chunk sent successfully', {
            chunk: chunkNumber,
            attempt,
            transactionsSent,
            totalTransactions,
            progress: `${((transactionsSent / totalTransactions) * 100).toFixed(
              1,
            )}%`,
          });

          break; // Success, exit retry loop
        } catch (error) {
          lastError = error as Error;
          console.error('[Queue] Failed to send chunk', {
            chunk: chunkNumber,
            attempt,
            error: lastError.message,
          });

          if (attempt < maxRetries) {
            // Exponential backoff: 1s, 2s, 4s
            const delayMs = Math.pow(2, attempt - 1) * 1000;
            console.log(
              `[Queue] Retrying chunk ${chunkNumber} in ${delayMs}ms...`,
            );
            await sleep(delayMs);
          }
        }
      }

      if (!success) {
        failedChunks.push(chunkNumber);
        console.error('[Queue] Chunk failed after all retries', {
          chunk: chunkNumber,
          error: lastError?.message,
        });
      }

      // Small delay between chunks to avoid rate limits
      if (i + chunkSize < statementItem.transaction_entries.length) {
        await sleep(100);
      }
    }

    // Summary
    if (failedChunks.length > 0) {
      const errorMsg = `Failed to send ${
        failedChunks.length
      } chunks: ${failedChunks.join(', ')}`;
      console.error('[Queue]', errorMsg);
      throw new Error(errorMsg);
    }

    console.log('[Queue] All transactions posted successfully', {
      totalSent: transactionsSent,
      totalChunks,
    });
  } catch (error) {
    console.error('[Queue] Critical error posting statement data:', error);
    throw error;
  }
}

/**
 * Post event to AWS SQS queue using AWS SDK
 */
async function postEventToQueue(event: IEventQueueData): Promise<any> {
  try {
    const client = ensureClient();

    // Validate event
    if (!event.event_name || !event.data) {
      throw new Error('Invalid event: missing event_name or data');
    }

    // Create timestamp object in the format expected by ParseQueueData
    const timeStampEvent = {
      timeStamp: event.timestamp || new Date().toISOString(),
      timeStampType: 'ISO',
    };

    console.log('[Queue] Preparing message for SQS', {
      eventName: event.event_name,
      dataLength: event.data?.length || 0,
      timestamp: timeStampEvent.timeStamp,
    });

    // Build SQS message params matching your backend's PostEventToQueue format
    const messageParams: any = {
      QueueUrl: queueConfig.queue_url,
      MessageBody: event.event_name, // MessageBody should be event_name (not data)
      MessageAttributes: {
        EventName: {
          DataType: 'String',
          StringValue: event.event_name,
        },
        Data: {
          DataType: 'String',
          StringValue: event.data, // This is where ParseQueueData extracts the actual data from
        },
        TimeStamp: {
          DataType: 'String',
          StringValue: JSON.stringify(timeStampEvent),
        },
      },
    };

    // Add MessageGroupId and MessageDeduplicationId for FIFO queues
    if (event.message_group_id) {
      messageParams.MessageGroupId = event.message_group_id;
    }
    if (event.message_deduplication_id) {
      messageParams.MessageDeduplicationId = event.message_deduplication_id;
    }

    const command = new SendMessageCommand(messageParams);

    console.log('[Queue] ========== SENDING TO SQS ==========');
    console.log('[Queue] Queue URL:', queueConfig.queue_url);
    console.log('[Queue] MessageBody:', event.event_name);
    if (event.message_group_id) {
      console.log('[Queue] MessageGroupId:', event.message_group_id);
    }
    if (event.message_deduplication_id) {
      console.log('[Queue] MessageDeduplicationId:', event.message_deduplication_id);
    }
    const response = await client.send(command);
    if (!response.MessageId) {
      throw new Error('No MessageId received from SQS');
    }

    console.log('[Queue] ✅ Message sent to SQS successfully', {
      messageId: response.MessageId,
      eventName: event.event_name,
      queueUrl: queueConfig.queue_url,
      timestamp: timeStampEvent.timeStamp,
    });

    return response;
  } catch (error) {
    const err = error as Error;
    console.error('[Queue] ❌ Error posting to SQS queue:', {
      error: err.message,
      name: err.name,
      stack: err.stack,
      queueUrl: queueConfig.queue_url,
    });
    throw error;
  }
}

/**
 * Test SQS connection
 */
export async function testConnection(): Promise<boolean> {
  try {
    console.log('[Queue] Testing SQS connection...');

    // Initialize client if not already done
    ensureClient();

    const testEvent: IEventQueueData = {
      event_name: 'TestConnection',
      data: JSON.stringify({
        test: true,
        timestamp: new Date().toISOString(),
      }),
      timestamp: new Date().toISOString(),
    };

    await postEventToQueue(testEvent);
    console.log('[Queue] SQS connection test SUCCESSFUL');
    return true;
  } catch (error) {
    console.error('[Queue] SQS connection test FAILED:', error);
    return false;
  }
}

/**
 * Reset the client (useful for credential updates)
 */
export function resetClient(): void {
  console.log('[Queue] Resetting SQS client');
  sqsClient = null;
}

/**
 * Update queue configuration
 */
export function updateConfig(newConfig: Partial<BDFQueueConfig>): void {
  console.log('[Queue] Updating configuration');
  queueConfig = { ...queueConfig, ...newConfig };
  // Reset client to pick up new config
  resetClient();
}
