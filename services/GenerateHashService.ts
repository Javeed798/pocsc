import { sha256 } from 'js-sha256';

export class GenerateHashService {
  static GenerateHash(REQ_PAYLOAD: {}[], SALT: string = ''): string {
    let content = '';
    // logger("req", REQ_PAYLOAD);
    REQ_PAYLOAD.forEach((val: any) => {
      Object.keys(val)
        .sort((a: string, b: string) => a.localeCompare(b))
        .forEach((values: any, i) => {
          if (values !== 'HASH') {
            if (i === Object.keys(val).length - 1) {
              content += `${values}=${val[values]}`;
            } else {
              content += `${values}=${val[values]}~`;
            }
          }
        });
    });
    content += `salt=${SALT}`;
    // logger("content", content);
    return sha256(content).toUpperCase();
  }
}
