export enum TransactionType {
  Credit = 'Credit',
  Debit = 'Debit',
}

export enum ActionType {
  Telegram = 'Telegram',
  Manual = 'Manual',
}

export interface ITransactionEntry {
  statement_date: string;
  narration: string;
  debit_amount?: number;
  credit_amount?: number;
  closing_balance: string;
  transaction_date: string;
  transaction_type: TransactionType;
  transaction_hash: string;
  status: string;
}

export interface IBankStatementData {
  name: string;
  accountNumber: string;
  clientId: string;
  mobileNumber: string;
  branch: string;
  ifsc: string;
  fromDate: string;
  toDate: string;
  file_id: string;
  file_name: string;
  txnData: ITransactionEntry[];
  upload_file_id: string;
  upload_file_name: string;
}

export interface ICreateBankStatementListRequest {
  recco_id: string;
  bank_name: string;
  account_number: string;
  action_type: ActionType;
  upload_file_name: string;
  upload_file_id: string;
  transaction_entries: ITransactionEntry[];
  chat_id?: string;
  instance_name?: string;
}

export interface IEventQueueData {
  event_name: string;
  data: string;
  timestamp: string;
  message_id?: string;
  message_group_id?: string;
  message_deduplication_id?: string;
}

export interface BDFQueueConfig {
  aws_iam_key: string;
  aws_iam_secret: string;
  sqs_region: string;
  queue_url: string;
}
