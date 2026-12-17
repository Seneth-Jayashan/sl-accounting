import zlib from "node:zlib";

/**
 * Extracts word/document.xml from a .docx buffer using Node's built-in zlib.
 */
function extractDocumentXml(buffer) {
  let offset = 0;
  while (offset + 30 <= buffer.length) {
    // Local file header signature: 0x04034b50
    if (buffer.readUInt32LE(offset) !== 0x04034b50) break;

    const compressionMethod = buffer.readUInt16LE(offset + 8);
    const compressedSize = buffer.readUInt32LE(offset + 18);
    const fileNameLength = buffer.readUInt16LE(offset + 26);
    const extraFieldLength = buffer.readUInt16LE(offset + 28);

    const nameStart = offset + 30;
    const nameEnd = nameStart + fileNameLength;
    const fileName = buffer.toString("utf8", nameStart, nameEnd);
    const dataStart = nameEnd + extraFieldLength;
    const dataEnd = dataStart + compressedSize;

    if (fileName === "word/document.xml") {
      const slice = buffer.subarray(dataStart, dataEnd);
      if (compressionMethod === 0) return slice.toString("utf8");
      if (compressionMethod === 8) return zlib.inflateRawSync(slice).toString("utf8");
      throw new Error(`Unsupported compression method: ${compressionMethod}`);
    }

    offset = dataEnd;
  }
  throw new Error("Could not find word/document.xml in the uploaded .docx file.");
}

function decodeXmlEntities(text) {
  return text
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'");
}

function extractParagraphs(xml) {
  const paragraphs = [];
  const pMatches = xml.match(/<w:p[\s>][\s\S]*?<\/w:p>/g) || [];
  for (const p of pMatches) {
    const tMatches = p.match(/<w:t[^>]*>([\s\S]*?)<\/w:t>/g) || [];
    const text = tMatches
      .map((t) => decodeXmlEntities(t.replace(/<[^>]+>/g, "")))
      .join("")
      .trim();
    if (text) paragraphs.push(text);
  }
  return paragraphs;
}

/**
 * Parses a .docx buffer into Quiz questions.
 * Supports:
 * - Questions starting with "Q1.", "1.", "1)", or plain text before options
 * - Options starting with "1.", "1)", "2.", "2)", "a.", "a)", "A.", etc.
 * - Correct answer marked with "*" at start/end of option, or "Answer: 2" / "Ans: B" line
 */
export function parseDocxQuiz(buffer) {
  const xml = extractDocumentXml(buffer);
  const lines = extractParagraphs(xml);

  const questions = [];
  let current = null;

  const optionRegex = /^(\*?)\s*(?:([1-9])|([a-dA-D]))[\.\)]\s+(.+)$/;
  const answerRegex = /^(?:answer|ans|correct)\s*[:\-]\s*([1-9]|[a-dA-D])/i;
  const questionPrefixRegex = /^(?:Q\s*\d+[\.\):]|\d+[\.\)])\s+(.+)$/i;

  const flushCurrent = () => {
    if (!current) return;
    if (current.options.length > 0) {
      if (!current.options.some((o) => o.isCorrect)) {
        current.options[0].isCorrect = true;
      }
      questions.push(current);
    }
    current = null;
  };

  for (const line of lines) {
    const ansMatch = line.match(answerRegex);
    if (ansMatch && current && current.options.length > 0) {
      const token = ansMatch[1].toUpperCase();
      const idx = /^[1-9]$/.test(token)
        ? Number(token) - 1
        : token.charCodeAt(0) - 65;
      if (idx >= 0 && idx < current.options.length) {
        current.options.forEach((o, i) => {
          o.isCorrect = i === idx;
        });
      }
      continue;
    }

    const optMatch = line.match(optionRegex);
    if (optMatch && current) {
      const hasStarPrefix = optMatch[1] === "*";
      let optText = optMatch[4].trim();
      const hasStarSuffix = optText.endsWith("*");
      if (hasStarSuffix) optText = optText.slice(0, -1).trim();

      current.options.push({
        optionText: optText,
        isCorrect: hasStarPrefix || hasStarSuffix,
      });
      continue;
    }

    // New question line
    if (!current || current.options.length > 0) {
      flushCurrent();
      const qMatch = line.match(questionPrefixRegex);
      current = {
        questionText: qMatch ? qMatch[1].trim() : line,
        questionType: "mcq",
        options: [],
        points: 1,
      };
    } else {
      // Continuation of question text before options start
      current.questionText = `${current.questionText}\n${line}`;
    }
  }

  flushCurrent();
  return questions;
}

