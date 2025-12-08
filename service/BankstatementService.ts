// import {
//   IBankStatementData,
//   ITransactionEntry,
//   TransactionType,
//   ICreateBankStatementListRequest,
//   ActionType,
// } from '../types/BankStatement';

// /**
//  * Format raw OCR text into structured bank statement data
//  */
// export async function formatBankStatement(
//   rawText: string,
//   file_id: string,
//   file_name: string,
// ): Promise<IBankStatementData> {
//   console.log('[Format] Starting formatBankStatement', {
//     file_id,
//     file_name,
//     rawLength: rawText?.length,
//   });
//   const result: IBankStatementData = {
//     name: '',
//     accountNumber: '',
//     clientId: '',
//     mobileNumber: '',
//     branch: '',
//     ifsc: '',
//     fromDate: '',
//     toDate: '',
//     file_id,
//     file_name,
//     txnData: [],
//     upload_file_id: file_id,
//     upload_file_name: file_name,
//   };

//   // Split raw text into lines and clean them
//   const lines = rawText
//     .split('\n')
//     .map((line: string) => line.trim())
//     .filter((line: string) => line.length > 0);
//   console.log('[Format] Total lines after cleanup:', lines.length);

//   // Detect bank type from the text
//   const bankType = detectBankType(lines);
//   console.log('[Format] Detected bank type:', bankType);

//   if (bankType === 'BLRY') {
//     console.log('bankType', bankType);
//     // Extract BLRY bank account information
//     const blryAccountInfo = extractBLRYAccountInfo(lines);
//     Object.assign(result, blryAccountInfo);
//     // Extract BLRY transactions
//     const blryTxns = extractBLRYTransactions(lines);
//     result.txnData = blryTxns;
//     console.log(
//       '[Format] BLRY account:',
//       blryAccountInfo.accountNumber,
//       'txns:',
//       blryTxns.length,
//     );
//   } else {
//     // Fallback to generic parsing if bank type not detected
//     // Extract account number - look for long numeric sequences
//     for (const line of lines) {
//       if (line.match(/^\d{15,25}$/)) {
//         result.accountNumber = line;
//         break;
//       }
//     }
//     // Process transactions
//     let i = 0;
//     while (i < lines.length) {
//       const line = lines[i];
//       // Check for transaction date pattern (DD-MM-YYYY) and convert to MM-DD-YYYY like PDF parser
//       const dateMatch = line.match(/^(\d{2})-(\d{2})-(\d{4})/);
//       if (dateMatch) {
//         // Convert DD-MM-YYYY to MM-DD-YYYY format (swap day and month)
//         const transactionDate = `${dateMatch[2]}-${dateMatch[1]}-${dateMatch[3]}`;

//         // Extract amounts and balance from the same line
//         let creditAmount = undefined;
//         let debitAmount = undefined;
//         let balance = '';
//         // Look for credit amount pattern: %amount (Cr) or amount (Cr)
//         const creditMatch = line.match(/[%]?(\d+(?:\.\d{2})?)\s*\(Cr\)/);
//         if (creditMatch) {
//           creditAmount = parseFloat(creditMatch[1]);
//         }
//         // Look for debit amount pattern: %amount (Dr) or amount (Dr)
//         const debitMatch = line.match(/[%X]?(\d+(?:\.\d{2})?)\s*\(Dr\)/);
//         if (debitMatch) {
//           debitAmount = parseFloat(debitMatch[1]);
//         }
//         // Extract balance - last number in the line
//         const balanceMatch = line.match(/(\d+(?:\.\d{2})?)$/);
//         if (balanceMatch) {
//           balance = balanceMatch[1];
//         }
//         // Get description from next line
//         let description = '';
//         if (i + 1 < lines.length) {
//           const nextLine = lines[i + 1];
//           // Check if next line is a description (starts with BY, UPI, etc.)
//           if (
//             !nextLine.match(/^\d{2}-\d{2}-\d{4}/) &&
//             (nextLine.includes('UPI') ||
//               nextLine.includes('BY') ||
//               nextLine.length > 10)
//           ) {
//             description = nextLine;
//             i++; // Skip the description line in next iteration
//           }
//         }
//         // Determine transaction type
//         let transactionType = '';
//         if (creditAmount) {
//           transactionType = TransactionType.Credit;
//         } else if (debitAmount) {
//           transactionType = TransactionType.Debit;
//         } else if (
//           description.toLowerCase().includes('upi cr') ||
//           description.toLowerCase().includes('credit')
//         ) {
//           transactionType = TransactionType.Credit;
//         } else {
//           transactionType = TransactionType.Debit;
//         }
//         // Add transaction to result
//         result.txnData.push({
//           statement_date: transactionDate,
//           narration: description,
//           debit_amount: debitAmount,
//           credit_amount: creditAmount,
//           closing_balance: balance,
//           transaction_date: transactionDate,
//           transaction_type: transactionType as TransactionType,
//         });
//       }
//       i++;
//     }
//   }
//   console.log('[Format] Completed with', result.txnData.length, 'transactions');
//   return result;
// }

// function detectBankType(lines: string[]): string {
//   // Check for BLRY bank indicators
//   for (const line of lines) {
//     if (
//       line.toLowerCase().includes('blry') ||
//       line.toLowerCase().includes('blry') ||
//       line.includes('BY UPI CR')
//     ) {
//       return 'BLRY';
//     }
//   }
//   return 'GENERIC';
// }

// function extractBLRYAccountInfo(lines: string[]): Partial<IBankStatementData> {
//   const info: Partial<IBankStatementData> = {
//     name: '',
//     accountNumber: '',
//     clientId: '',
//     mobileNumber: '',
//     branch: 'BLRY Bank',
//     ifsc: '',
//     fromDate: '',
//     toDate: '',
//   };

//   for (let i = 0; i < lines.length; i++) {
//     const line = lines[i];

//     // Look for account number after "Account Number" text
//     if (line.toLowerCase().includes('account number')) {
//       if (i + 1 < lines.length) {
//         const nextLine = lines[i + 1];
//         if (nextLine.match(/^\d{15,25}$/)) {
//           info.accountNumber = nextLine;
//         }
//       }
//     }

//     // Extract account number from long numeric sequences
//     if (line.match(/^\d{18,25}$/)) {
//       info.accountNumber = line;
//     }
//   }

//   console.log('[BLRY] Account info parsed:', info.accountNumber);
//   return info;
// }

// // Normalize common OCR artifacts in numeric strings
// function normalizeNumericString(input: string): string {
//   let s = input;
//   s = s.replace(/[Oo]/g, '0'); // O/o -> 0
//   s = s.replace(/u(?=\d)/g, '1'); // 'u400' -> '1400' (best-effort)
//   s = s.replace(/\s/g, '');
//   s = s.replace(/,/g, '');
//   return s;
// }

// function parseAmountWithType(line: string): {
//   amount?: number;
//   type?: TransactionType;
// } {
//   const cleaned = line.replace(/[%]/g, '').replace(/\s+/g, ' ');
//   // Find '(Cr)' or '(Dr)'
//   const type = cleaned.match(/\((Cr|DR|Dr|cr|dr)\)/)?.[1];
//   const numRaw = cleaned.match(/(\d[\d,]*[\.\dOo]*\d)/)?.[1];
//   if (!type || !numRaw) return {};
//   const normalized = normalizeNumericString(numRaw);
//   const amount = parseFloat(normalized);
//   if (Number.isNaN(amount)) return {};
//   return {
//     amount,
//     type: /cr/i.test(type) ? TransactionType.Credit : TransactionType.Debit,
//   };
// }

// function extractBLRYTransactions(lines: string[]): ITransactionEntry[] {
//   const transactions: ITransactionEntry[] = [];

//   // Identify section starts
//   let startIndex = 0;
//   for (let i = 0; i < lines.length; i++) {
//     const lower = lines[i].toLowerCase();
//     if (
//       lower.includes('view the transactions') ||
//       lower.includes('date / remarks') ||
//       lower.includes('date/ remarks') ||
//       lower.includes('date /remarks')
//     ) {
//       startIndex = i + 1;
//       break;
//     }
//   }

//   // Capture balances after the 'Balance' header
//   let balanceIndex = -1;
//   for (let i = startIndex; i < lines.length; i++) {
//     if (lines[i].toLowerCase().includes('balance')) {
//       balanceIndex = i + 1;
//       break;
//     }
//   }

//   const balances: string[] = [];
//   if (balanceIndex !== -1) {
//     for (let i = balanceIndex; i < lines.length; i++) {
//       const m = lines[i].match(/\d[\d,]*[\.\d]*\d$/);
//       if (m) {
//         const norm = normalizeNumericString(m[0]);
//         if (!Number.isNaN(parseFloat(norm))) {
//           balances.push(norm);
//         }
//       }
//     }
//   }
//   console.log('[BLRY] Balance lines detected:', balances.length);

//   // Collect dates, descriptions, and amounts in reading order
//   const dates: string[] = [];
//   const descriptions: string[] = [];
//   const amountEntries: Array<{ amount: number; type: TransactionType }> = [];

//   const isDescription = (txt: string) => {
//     const t = txt.trim().toLowerCase();
//     if (!t) return false;
//     if (t.includes('account number')) return false;
//     if (t.includes('debit/credit')) return false;
//     if (t.includes('view statement')) return false;
//     if (t.includes('view the transactions')) return false;
//     if (t === 'blry bank') return false;
//     if (
//       t === 'date / remarks' ||
//       t === 'date/ remarks' ||
//       t === 'date /remarks'
//     )
//       return false;
//     if (/^[|*t]+$/.test(t)) return false;
//     if (/^llail\s*\(\d+\)$/.test(t)) return false;
//     if (/^\d{12,}$/.test(t)) return false;
//     return (
//       t.startsWith('by ') ||
//       t.includes('upi') ||
//       /up\/?cr|upi\/cr/i.test(t) ||
//       t.length > 12
//     );
//   };

//   const endScan = balanceIndex === -1 ? lines.length : balanceIndex;
//   for (let i = startIndex; i < endScan; i++) {
//     const line = lines[i];

//     // Date
//     const dateMatch = line.match(/^(\d{2})-(\d{2})-(\d{4})/);
//     if (dateMatch) {
//       dates.push(`${dateMatch[2]}-${dateMatch[1]}-${dateMatch[3]}`);
//       continue;
//     }

//     // Amount
//     if (/\((?:Cr|DR|Dr|cr|dr)\)/.test(line)) {
//       const parsed = parseAmountWithType(line);
//       if (parsed.amount !== undefined && parsed.type) {
//         amountEntries.push({ amount: parsed.amount, type: parsed.type });
//       }
//       continue;
//     }

//     // Description (can span multiple lines)
//     if (isDescription(line)) {
//       let desc = line;
//       // merge subsequent short continuation segments that are not dates or amounts
//       let j = i + 1;
//       while (j < endScan) {
//         const nxt = lines[j];
//         if (/^(\d{2})-(\d{2})-(\d{4})/.test(nxt)) break;
//         if (/\((?:Cr|DR|Dr|cr|dr)\)/.test(nxt)) break;
//         if (!nxt.trim()) break;
//         if (!isDescription(nxt)) break;
//         desc += ' ' + nxt;
//         i = j;
//         j++;
//       }
//       descriptions.push(desc);
//     }
//   }

//   console.log(
//     '[BLRY] Counts => dates:',
//     dates.length,
//     'descriptions:',
//     descriptions.length,
//     'amounts:',
//     amountEntries.length,
//   );
//   const count = Math.min(
//     descriptions.length,
//     amountEntries.length,
//     Math.max(dates.length, 1),
//   );
//   for (let k = 0; k < count; k++) {
//     const statement_date = (dates[k] || dates[dates.length - 1] || '').trim();
//     const narration = (descriptions[k] || '').trim();
//     const amountInfo = amountEntries[k];
//     const closing_balance = balances[k] || '';

//     let debit_amount: number | undefined = undefined;
//     let credit_amount: number | undefined = undefined;
//     let transaction_type: TransactionType = TransactionType.Credit;
//     if (amountInfo) {
//       if (amountInfo.type === TransactionType.Credit) {
//         credit_amount = amountInfo.amount;
//         transaction_type = TransactionType.Credit;
//       } else {
//         debit_amount = amountInfo.amount;
//         transaction_type = TransactionType.Debit;
//       }
//     } else {
//       // Fallback from narration keywords
//       const lower = narration.toLowerCase();
//       if (lower.includes('(dr)') || lower.includes(' debit')) {
//         transaction_type = TransactionType.Debit;
//       }
//     }

//     const isNumericOnlyNarration = /^\d{12,}$/.test(narration);
//     if (
//       !isNumericOnlyNarration &&
//       (debit_amount !== undefined || credit_amount !== undefined) &&
//       narration
//     ) {
//       transactions.push({
//         statement_date,
//         narration,
//         debit_amount,
//         credit_amount,
//         closing_balance,
//         transaction_date: statement_date,
//         transaction_type,
//       });
//     }
//   }

//   console.log('[BLRY] Built transactions:', transactions.length);
//   return transactions;
// }

// /**
//  * Create bank statement request object for queue processing
//  */
// export function createBankStatementRequest(
//   statementData: IBankStatementData,
// ): ICreateBankStatementListRequest {
//   return {
//     recco_id: '',
//     bank_name: statementData.branch,
//     account_name: statementData.name,
//     action_type: ActionType.Telegram,
//     upload_file_name: statementData.upload_file_name,
//     upload_file_id: statementData.upload_file_id,
//     transaction_entries: statementData.txnData,
//     chat_id: '',
//   };
// }

import {
  IBankStatementData,
  ITransactionEntry,
  TransactionType,
  ICreateBankStatementListRequest,
  ActionType,
} from '../types/BankStatement';
import { GenerateHashService } from './GenerateHashService';
import { HASH_CONFIG } from '../config/HashConfig';

/**
 * Format raw OCR text into structured bank statement data
 */
export async function formatBankStatement(
  rawText: string,
  file_id: string,
  file_name: string,
): Promise<IBankStatementData> {
  console.log('[Format] Starting formatBankStatement', {
    file_id,
    file_name,
    rawLength: rawText?.length,
  });

  const result: IBankStatementData = {
    name: '',
    accountNumber: '',
    clientId: '',
    mobileNumber: '',
    branch: '',
    ifsc: '',
    fromDate: '',
    toDate: '',
    file_id,
    file_name,
    txnData: [],
    upload_file_id: file_id,
    upload_file_name: file_name,
  };

  // Split raw text into lines and clean them
  const lines = rawText
    .split('\n')
    .map((line: string) => line.trim())
    .filter((line: string) => line.length > 0);
  console.log('[Format] Total lines after cleanup:', lines.length);
  console.log('[Format] First 10 lines:', lines.slice(0, 10));

  // Detect bank type from the text
  const bankType = detectBankType(lines);
  console.log('[Format] Detected bank type:', bankType);

  if (bankType === 'BLRY') {
    console.log('[Format] Processing BLRY bank statement');
    // Extract BLRY bank account information
    const blryAccountInfo = extractBLRYAccountInfo(lines);
    Object.assign(result, blryAccountInfo);
    // Extract BLRY transactions
    const blryTxns = extractBLRYTransactions(lines);
    result.txnData = blryTxns;
    console.log(
      '[Format] BLRY account:',
      blryAccountInfo.accountNumber,
      'txns:',
      blryTxns.length,
    );
  } else {
    // Fallback to generic parsing if bank type not detected
    console.log('[Format] Using generic parsing');
    // Extract account number - look for long numeric sequences
    for (const line of lines) {
      if (line.match(/^\d{15,25}$/)) {
        result.accountNumber = line;
        break;
      }
    }
    // Process transactions
    let i = 0;
    while (i < lines.length) {
      const line = lines[i];
      // Check for transaction date pattern (DD-MM-YYYY) and convert to MM-DD-YYYY like PDF parser
      const dateMatch = line.match(/^(\d{2})-(\d{2})-(\d{4})/);
      if (dateMatch) {
        // Convert DD-MM-YYYY to MM-DD-YYYY format (swap day and month)
        const transactionDate = `${dateMatch[2]}-${dateMatch[1]}-${dateMatch[3]}`;

        // Extract amounts and balance from the same line
        let creditAmount = undefined;
        let debitAmount = undefined;
        let balance = '';
        // Look for credit amount pattern: %amount (Cr) or amount (Cr)
        const creditMatch = line.match(/[%*]?(\d+(?:\.\d{2})?)\s*\(Cr\)/i);
        if (creditMatch) {
          creditAmount = parseFloat(creditMatch[1]);
        }
        // Look for debit amount pattern: %amount (Dr) or amount (Dr)
        const debitMatch = line.match(/[%X*]?(\d+(?:\.\d{2})?)\s*\(Dr\)/i);
        if (debitMatch) {
          debitAmount = parseFloat(debitMatch[1]);
        }
        // Extract balance - last number in the line
        const balanceMatch = line.match(/(\d+(?:\.\d{2})?)$/);
        if (balanceMatch) {
          balance = balanceMatch[1];
        }
        // Get description from next line
        let description = '';
        if (i + 1 < lines.length) {
          const nextLine = lines[i + 1];
          // Check if next line is a description (starts with BY, UPI, etc.)
          if (
            !nextLine.match(/^\d{2}-\d{2}-\d{4}/) &&
            (nextLine.includes('UPI') ||
              nextLine.includes('BY') ||
              nextLine.length > 10)
          ) {
            description = nextLine;
            i++; // Skip the description line in next iteration
          }
        }
        // Determine transaction type
        let transactionType = '';
        if (creditAmount) {
          transactionType = TransactionType.Credit;
        } else if (debitAmount) {
          transactionType = TransactionType.Debit;
        } else if (
          description.toLowerCase().includes('upi cr') ||
          description.toLowerCase().includes('credit')
        ) {
          transactionType = TransactionType.Credit;
        } else {
          transactionType = TransactionType.Debit;
        }
        // Add transaction to result with hash
        const base = {
          statement_date: transactionDate,
          narration: description,
          debit_amount: debitAmount,
          credit_amount: creditAmount,
          closing_balance: balance,
          transaction_date: transactionDate,
          transaction_type: transactionType as TransactionType,
        } as Omit<ITransactionEntry, 'transaction_hash'>;
        result.txnData.push({ ...base, transaction_hash: buildTxnHash(base) });
      }
      i++;
    }
  }
  console.log('[Format] Completed with', result.txnData.length, 'transactions');
  return result;
}

function detectBankType(lines: string[]): string {
  // Check for BLRY bank indicators
  for (const line of lines) {
    const lower = line.toLowerCase();
    if (lower.includes('blry') || lower.includes('by upi cr')) {
      return 'BLRY';
    }
  }
  return 'GENERIC';
}

/**
 * Build transaction hash using the new GenerateHashService logic
 */
function buildTxnHash(
  txn: Omit<ITransactionEntry, 'transaction_hash'>,
): string {
  // Prepare transaction data in the format expected by GenerateHashService
  const transactionData = {
    statement_date: txn.statement_date || '',
    transaction_date: txn.transaction_date || '',
    transaction_type: String(txn.transaction_type || ''),
    narration: (txn.narration || '').trim(),
    debit_amount: (txn.debit_amount ?? '').toString(),
    credit_amount: (txn.credit_amount ?? '').toString(),
    closing_balance: txn.closing_balance || '',
  };

  // Use GenerateHashService with the configured salt
  return GenerateHashService.GenerateHash(
    [transactionData],
    HASH_CONFIG.PSP_V0_SALT,
  );
}

function extractBLRYAccountInfo(lines: string[]): Partial<IBankStatementData> {
  const info: Partial<IBankStatementData> = {
    name: '',
    accountNumber: '',
    clientId: '',
    mobileNumber: '',
    branch: 'BLRY Bank',
    ifsc: '',
    fromDate: '',
    toDate: '',
  };

  console.log('[BLRY] Searching for account number in', lines.length, 'lines');

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();

    // Look for account number after "Account Number" text
    if (line.toLowerCase().includes('account number')) {
      console.log('[BLRY] Found "Account Number" label at line', i);
      // Check next few lines for account number
      for (let j = 1; j <= 3 && i + j < lines.length; j++) {
        const nextLine = lines[i + j].trim();
        const normalized = normalizeNumericString(nextLine);

        // Check if normalized line looks like an account number (15-26 digits)
        if (normalized.match(/^\d{15,26}$/)) {
          info.accountNumber = normalized;
          console.log(
            '[BLRY] ✅ Found account number after label:',
            normalized,
            '(original:',
            nextLine,
            ')',
          );
          break;
        }
      }
    }

    // Extract account number from long numeric/alphanumeric sequences
    // Normalize first to handle OCR errors (o->0, I->1, etc.)
    const normalized = normalizeNumericString(line);

    // Match sequences that look like account numbers (15-26 digits after normalization)
    if (normalized.match(/^\d{15,26}$/)) {
      info.accountNumber = normalized;
      console.log(
        '[BLRY] ✅ Found account number from pattern at line',
        i,
        ':',
        normalized,
        '(original:',
        line,
        ')',
      );
    }

    // Also check for account number patterns with common prefixes or OCR errors
    const accountMatch = line.match(
      /(?:account\s*(?:number|no)?[\s:]*)?([o0]{1,3}\d{15,26})/i,
    );
    if (accountMatch) {
      const normalizedAccount = normalizeNumericString(accountMatch[1]);
      if (normalizedAccount.match(/^\d{15,26}$/)) {
        info.accountNumber = normalizedAccount;
        console.log(
          '[BLRY] ✅ Found account number from regex:',
          normalizedAccount,
          '(original:',
          accountMatch[1],
          ')',
        );
      }
    }
  }

  console.log('[BLRY] ========================================');
  console.log(
    '[BLRY] 🎯 FINAL ACCOUNT NUMBER:',
    info.accountNumber || 'NOT FOUND',
  );
  console.log('[BLRY] ========================================');

  return info;
}

// Normalize common OCR artifacts in numeric strings
function normalizeNumericString(input: string): string {
  let s = input;
  s = s.replace(/[Oo]/g, '0'); // O/o -> 0
  s = s.replace(/[Il|]/g, '1'); // I/l/| -> 1
  s = s.replace(/[Ss$]/g, '5'); // S/s/$ -> 5
  s = s.replace(/u(?=\d)/g, '1'); // 'u400' -> '1400'
  s = s.replace(/\s/g, '');
  s = s.replace(/,/g, '');
  return s;
}

function parseAmountWithType(line: string): {
  amount?: number;
  type?: TransactionType;
} {
  const cleaned = line.replace(/[%*]/g, '').replace(/\s+/g, ' ');
  // Find '(Cr)' or '(Dr)' - case insensitive
  const typeMatch = cleaned.match(/\((Cr|DR|Dr|cr|dr|pr)\)?/i);
  if (!typeMatch) return {};

  const type = typeMatch[1];

  // Extract number before the (Cr)/(Dr)
  const beforeType = cleaned.substring(0, cleaned.indexOf('('));
  const numMatch = beforeType.match(/(\d[\d,]*\.?\d*)/);

  if (!numMatch) return {};

  const numRaw = numMatch[1];
  const normalized = normalizeNumericString(numRaw);
  const amount = parseFloat(normalized);

  if (Number.isNaN(amount)) return {};

  // 'pr' is likely OCR error for 'Dr', 'cr' is credit
  const isCr = /cr/i.test(type);
  const isPr = /pr/i.test(type);

  return {
    amount,
    type: isCr || isPr ? TransactionType.Credit : TransactionType.Debit,
  };
}

function extractBLRYTransactions(lines: string[]): ITransactionEntry[] {
  console.log(
    '[BLRY] Starting transaction extraction from',
    lines.length,
    'lines',
  );

  // Find where transactions start
  let startIndex = 0;
  for (let i = 0; i < lines.length; i++) {
    const lower = lines[i].toLowerCase();
    if (
      lower.includes('date / remarks') ||
      lower.includes('date/ remarks') ||
      lower.includes('date /remarks') ||
      lower.includes('debit/credit')
    ) {
      startIndex = i + 1;
      break;
    }
  }

  // Find where balance section starts
  let balanceStartIndex = -1;
  for (let i = startIndex; i < lines.length; i++) {
    if (lines[i].toLowerCase().trim() === 'balance') {
      balanceStartIndex = i + 1;
      break;
    }
  }

  // Extract balances
  const balances: string[] = [];
  if (balanceStartIndex !== -1) {
    for (let i = balanceStartIndex; i < lines.length; i++) {
      const line = lines[i];
      const balanceMatch = line.match(/^(\d+\.?\d*)$/);
      if (balanceMatch) {
        const norm = normalizeNumericString(balanceMatch[1]);
        if (!Number.isNaN(parseFloat(norm))) balances.push(norm);
      }
    }
  }
  console.log('[BLRY] Extracted balances:', balances.length);

  // Prepare arrays with indices for deterministic pairing
  const endIndex =
    balanceStartIndex !== -1 ? balanceStartIndex - 1 : lines.length;
  type DateEntry = { idx: number; date: string };
  type DescEntry = { idx: number; text: string };
  type AmtEntry = { idx: number; amount: number; type: TransactionType };

  const dateEntries: DateEntry[] = [];
  const descEntries: DescEntry[] = [];
  const amountEntries: AmtEntry[] = [];

  const isNoise = (t: string) => {
    const s = t.trim().toLowerCase();
    if (!s) return true;
    if (s.includes('blry bank')) return true;
    if (s.includes('view statement')) return true;
    if (s.includes('view the transactions')) return true;
    if (s.includes('account number')) return true;
    if (s.includes('debit/credit')) return true;
    if (s.includes('same data - not captured')) return true;
    if (s === '<') return true;
    if (/^al\s*\(\d+\)$/.test(s)) return true; // notification text like 'al (18)'
    if (/^[|*t]+$/.test(s)) return true;
    return false;
  };

  const isDesc = (t: string) => {
    const s = t.trim();
    const lower = s.toLowerCase();
    if (isNoise(s)) return false;
    if (/^\d{12,}$/.test(s)) return false; // raw account numbers
    return (
      lower.startsWith('by ') ||
      lower.includes('upi') ||
      /up\/?cr|upi\/cr/i.test(lower) ||
      s.length > 12
    );
  };

  for (let i = startIndex; i < endIndex; i++) {
    const raw = lines[i];
    if (isNoise(raw)) continue;

    const dateMatch = raw.match(/^(\d{2})-(\d{2})-(\d{4}|\d{3}[s5])/);
    if (dateMatch) {
      let year = dateMatch[3];
      if (year.includes('s')) year = year.replace('s', '5');
      const date = `${dateMatch[2]}-${dateMatch[1]}-${year}`;
      dateEntries.push({ idx: i, date });
      continue;
    }

    const amt = parseAmountWithType(raw);
    if (amt.amount !== undefined && amt.type) {
      amountEntries.push({ idx: i, amount: amt.amount, type: amt.type });
      continue;
    }

    if (isDesc(raw)) {
      // merge short continuation lines
      let text = raw;
      let j = i + 1;
      while (j < endIndex) {
        const nxt = lines[j];
        if (!nxt || isNoise(nxt)) break;
        if (/^(\d{2})-(\d{2})-(\d{4}|\d{3}[s5])/.test(nxt)) break;
        if (parseAmountWithType(nxt).amount !== undefined) break;
        if (!isDesc(nxt)) break;
        text += ' ' + nxt;
        i = j;
        j++;
      }
      descEntries.push({ idx: i, text: text.trim() });
    }
  }

  const transactions: ITransactionEntry[] = [];
  const count = Math.min(
    balances.length,
    amountEntries.length,
    descEntries.length,
  );
  for (let k = 0; k < count; k++) {
    const desc = descEntries[k];
    const amt = amountEntries[k];
    const cutoff = Math.min(desc.idx, amt.idx);
    const dateEntry =
      [...dateEntries].reverse().find(d => d.idx <= cutoff) || dateEntries[0];
    const date = dateEntry ? dateEntry.date : '';
    const balance = balances[k] || '';

    const base = {
      statement_date: date,
      narration: desc.text,
      debit_amount: amt.type === TransactionType.Debit ? amt.amount : undefined,
      credit_amount:
        amt.type === TransactionType.Credit ? amt.amount : undefined,
      closing_balance: balance,
      transaction_date: date,
      transaction_type: amt.type,
    } as Omit<ITransactionEntry, 'transaction_hash'>;

    transactions.push({ ...base, transaction_hash: buildTxnHash(base) });
  }

  console.log('[BLRY] Built transactions (paired):', transactions.length);
  return transactions;
}

/**
 * Create bank statement request object for queue processing
 */
export function createBankStatementRequest(
  statementData: IBankStatementData,
): ICreateBankStatementListRequest {
  return {
    recco_id: '',
    bank_name: statementData.branch,
    account_number: statementData.accountNumber,
    action_type: ActionType.Telegram,
    upload_file_name: statementData.upload_file_name,
    upload_file_id: statementData.upload_file_id,
    transaction_entries: statementData.txnData,
    chat_id: '',
  };
}

export async function formatExcelScreenshotTransactionData(
  rawText: string,
  file_id: string,
  file_name: string,
): Promise<IBankStatementData> {
  console.log('[Format] Starting formatScreenshotTransactionData', {
    file_id,
    file_name,
    rawLength: rawText?.length,
  });

  const result: IBankStatementData = {
    name: '',
    accountNumber: '',
    clientId: '',
    mobileNumber: '',
    branch: '',
    ifsc: '',
    fromDate: '',
    toDate: '',
    file_id,
    file_name,
    txnData: [],
    upload_file_id: file_id,
    upload_file_name: file_name,
  };

  // Split raw text into lines and clean them
  const lines = rawText
    .split('\n')
    .map((line: string) => line.trim())
    .filter((line: string) => line.length > 0);

  console.log('[Format] Total lines after cleanup:', lines.length);

  // Try to identify table structure and extract column headers
  const columnHeaders = identifyColumns(lines);
  console.log('[Format] Identified columns:', columnHeaders);

  // Extract transactions from the data
  const transactions = extractScreenshotTransactions(lines, columnHeaders);
  result.txnData = transactions;

  // Try to extract account number if present
  result.accountNumber = extractAccountNumber(lines);

  // Extract date range from transactions if available
  if (transactions.length > 0) {
    const dates = transactions
      .map(txn => txn.transaction_date)
      .filter(date => date)
      .sort();

    if (dates.length > 0) {
      result.fromDate = dates[0];
      result.toDate = dates[dates.length - 1];
    }
  }

  console.log('[Format] Completed with', result.txnData.length, 'transactions');
  return result;
}

function identifyColumns(lines: string[]): Record<string, number> {
  const columnMap: Record<string, number> = {};

  // Look for common column headers
  const headerPatterns = [
    {
      key: 'transactionDate',
      patterns: ['transaction date', 'date', 'txn date'],
    },
    { key: 'amount', patterns: ['amount', 'debit', 'credit'] },
    { key: 'accountNumber', patterns: ['account', 'acc no', 'account number'] },
    { key: 'bank', patterns: ['bank', 'payee bank', 'payer bank'] },
    {
      key: 'reference',
      patterns: ['reference', 'bank reference', 'customer reference'],
    },
    {
      key: 'narration',
      patterns: ['narration', 'description', 'remarks', 'payer rem'],
    },
    { key: 'status', patterns: ['status'] },
    { key: 'mobile', patterns: ['mobile', 'payee mobile'] },
    { key: 'ifsc', patterns: ['ifsc', 'payee ifsc'] },
    { key: 'transactionType', patterns: ['transaction', 'type', 'product'] },
  ];

  // Try to find header line
  for (let i = 0; i < Math.min(20, lines.length); i++) {
    const line = lines[i].toLowerCase();
    for (const header of headerPatterns) {
      for (const pattern of header.patterns) {
        if (line.includes(pattern)) {
          columnMap[header.key] = i;
          break;
        }
      }
    }
  }

  return columnMap;
}

function extractAccountNumber(lines: string[]): string {
  // Look for account numbers (typically 10-16 digits)
  for (const line of lines) {
    const accountMatch = line.match(/\b(\d{10,16})\b/);
    if (accountMatch && !line.includes('E+')) {
      // Exclude scientific notation like 6.6E+09
      return accountMatch[1];
    }
  }
  return '';
}

function extractScreenshotTransactions(
  lines: string[],
  _columnHeaders: Record<string, number>,
): ITransactionEntry[] {
  const transactions: ITransactionEntry[] = [];

  // Parse each line looking for transaction data
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];

    // Check if line contains a date pattern (YYYY-MM-DD or DD-MM-YYYY or DD/MM/YYYY)
    const datePattern = /(\d{4}-\d{2}-\d{2})|(\d{2}[-/]\d{2}[-/]\d{4})/;
    const dateMatch = line.match(datePattern);

    if (dateMatch) {
      let transactionDate = dateMatch[0];

      // Normalize date format to MM-DD-YYYY
      if (transactionDate.match(/^\d{4}-\d{2}-\d{2}/)) {
        // YYYY-MM-DD format
        const parts = transactionDate.split('-');
        transactionDate = `${parts[1]}-${parts[2]}-${parts[0]}`;
      } else if (transactionDate.match(/^\d{2}[-\/]\d{2}[-\/]\d{4}/)) {
        // DD-MM-YYYY or DD/MM/YYYY format
        const parts = transactionDate.split('/');
        transactionDate = `${parts[1]}-${parts[0]}-${parts[2]}`;
      }

      // Extract amounts from the line
      const amounts = line.match(/\b(\d+(?:\.\d{1,2})?)\b/g) || [];
      let debitAmount: number | undefined;
      let creditAmount: number | undefined;
      let balance = '';

      // Try to identify amount, account, and balance
      const numericValues = amounts
        .filter(val => !val.match(/^\d{4}$/) && parseFloat(val) < 1e10) // Filter out years and large scientific numbers
        .map(val => parseFloat(val));

      if (numericValues.length > 0) {
        // First numeric value might be amount
        const amount = numericValues[0];

        // Determine if credit or debit based on keywords
        if (
          line.toLowerCase().includes('credit') ||
          line.toLowerCase().includes('cr')
        ) {
          creditAmount = amount;
        } else {
          debitAmount = amount;
        }

        // Last value might be balance
        if (numericValues.length > 1) {
          balance = numericValues[numericValues.length - 1].toString();
        }
      }

      // Extract description/narration
      let narration = '';
      const descriptionPatterns = [
        'Payment',
        'UPI',
        'IMPS',
        'NEFT',
        'Test',
        'RTGS',
      ];
      for (const pattern of descriptionPatterns) {
        if (line.includes(pattern)) {
          const idx = line.indexOf(pattern);
          narration = line.substring(idx).split(/\s{2,}/)[0]; // Get text until double space
          break;
        }
      }

      // Look for additional info in next lines
      if (i + 1 < lines.length && narration === '') {
        const nextLine = lines[i + 1];
        if (!nextLine.match(datePattern)) {
          narration = nextLine;
        }
      }

      // Determine transaction type
      let transactionType = TransactionType.Debit;
      if (creditAmount || line.toLowerCase().includes('credit')) {
        transactionType = TransactionType.Credit;
      }

      // Extract status if present
      let status = '';
      if (line.toLowerCase().includes('completed')) {
        status = 'SettlementCompleted';
      } else if (line.toLowerCase().includes('failed')) {
        status = 'Failed';
      } else if (line.toLowerCase().includes('pending')) {
        status = 'Pending';
      }

      // Build transaction object
      const base = {
        statement_date: transactionDate,
        narration: narration || line.substring(0, 50),
        debit_amount: debitAmount,
        credit_amount: creditAmount,
        closing_balance: balance,
        transaction_date: transactionDate,
        transaction_type: transactionType as TransactionType,
      } as Omit<ITransactionEntry, 'transaction_hash'>;

      transactions.push({
        ...base,
        transaction_hash: buildTxnHash(base),
        status,
      });
    }
  }

  return transactions;
}
