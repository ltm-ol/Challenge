package com.challenge;


import java.io.*;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FastVersion {

    private static final int THREAD_COUNT = 12;

    public static final int BATCH_BUFFER = 50_000;

    private static final Map<ByteArrayWrapper, Result> RESULT_MAP = new ConcurrentHashMap<>(1000);

    private static final List<Result> TOP_HIGH_CTR = new ArrayList<>(11);

    private static final List<Result> TOP_LOW_CPA = new ArrayList<>(11);

    private static final List<ProcessThread> THREADS = new ArrayList<>();

    public static void main(String[] args) {
        long start = System.currentTimeMillis();

        String inputPath = null;
        String outputFolder = null;

        for (int i = 0; i < args.length; i++) {
            if ("--input".equals(args[i]) && i + 1 < args.length) {
                inputPath = args[++i];
            } else if ("--output".equals(args[i]) && i + 1 < args.length) {
                outputFolder = args[++i];
            }
        }

        if (inputPath == null || inputPath.contains("\0")) {
            System.err.println("Invalid input file name: " + inputPath);
            return;
        }

        if (outputFolder == null || outputFolder.contains("\0")) {
            System.err.println("Invalid output directory name : " + outputFolder);
            return;
        }

        try (
                RandomAccessFile reader = new RandomAccessFile(inputPath, "r");
                FileChannel channel = reader.getChannel();
        ) {
            long fileSize = channel.size();
            long part = (long) Math.ceil((double) fileSize / THREAD_COUNT);
            long currentOffset = 0;

            int byteRead;
            while ((byteRead = reader.read()) != -1) {
                currentOffset++;
                if (((char) byteRead) == '\n') break;
            }

            for (int i = 0; i < THREAD_COUNT; i++) {
                long limit;
                if (i == THREAD_COUNT - 1) {
                    limit = fileSize - currentOffset;
                } else {
                    limit = part;
                }

                ProcessThread processThread = new ProcessThread(currentOffset, limit, channel);
                THREADS.add(processThread);
                processThread.index = i;
                processThread.buffer = channel.map(FileChannel.MapMode.READ_ONLY, currentOffset, limit);

                if (i > 0) {
                    THREADS.get(i - 1).nextBuffer = processThread.buffer;
                }

                currentOffset = currentOffset + limit;

            }

            ExecutorService executorService = Executors.newVirtualThreadPerTaskExecutor();
            try (executorService) {
                THREADS.forEach((executorService::submit));
            }

            outer:
            while (true) {
                for (ProcessThread processThread : THREADS) {
                    if (!processThread.done) continue outer;
                }
                break;
            }

            processTop10(outputFolder);

        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        System.out.printf("Process run in %d ms \n", System.currentTimeMillis() - start);
    }

    public static void processTop10(String outputFolder) {
        Set<Map.Entry<ByteArrayWrapper, Result>> results = RESULT_MAP.entrySet();

        for (Map.Entry<ByteArrayWrapper, Result> resultEntry : results) {
            ByteArrayWrapper keyBytes = resultEntry.getKey();
            Result result = resultEntry.getValue();

            if (keyBytes == null || result == null) continue;

            result.id = keyBytes.toString();
            double currentCTR = result.getCtr();
            Double currentCpa = result.getCpa();

            if (TOP_HIGH_CTR.isEmpty()) {
                TOP_HIGH_CTR.add(result);
            } else {
                boolean insert = false;
                int size = TOP_HIGH_CTR.size();
                for (int i = 0; i < size; i++) {
                    Result currentTopResult = TOP_HIGH_CTR.get(i);
                    if (currentTopResult == null) break;

                    if (currentTopResult.getCtr() < currentCTR) {
                        TOP_HIGH_CTR.add(i, result);
                        if (TOP_HIGH_CTR.size() > 10) TOP_HIGH_CTR.remove(10);
                        insert = true;
                        break;
                    }
                }
                if (!insert && size < 10) TOP_HIGH_CTR.add(result);
            }

            if (currentCpa == null) continue;

            if (TOP_LOW_CPA.isEmpty()) {
                TOP_LOW_CPA.add(result);
            } else {
                boolean insert = false;
                int size = TOP_LOW_CPA.size();
                for (int i = 0; i < size; i++) {
                    Result currentTopResult = TOP_LOW_CPA.get(i);
                    if (currentTopResult == null) break;

                    if (currentTopResult.getCpa() > currentCpa) {
                        TOP_LOW_CPA.add(i, result);
                        if (TOP_LOW_CPA.size() > 10) TOP_LOW_CPA.remove(10);
                        insert = true;
                        break;
                    }
                }
                if (!insert && size < 10) TOP_LOW_CPA.add(result);
            }
        }

        Path path = new File(outputFolder).toPath();
        if (!Files.exists(path)) {
            try {
                Files.createDirectory(path);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        writeResults(new File(outputFolder, "top_high_ctr.csv"), TOP_HIGH_CTR);
        writeResults(new File(outputFolder, "top_low_cpa.csv"), TOP_LOW_CPA);
    }

    private static void writeResults(File outputFile, List<Result> results) {
        if (!outputFile.exists()) {
            try {
                outputFile.createNewFile();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        try (FileWriter writer = new FileWriter(outputFile, false)) {
            writer.write("campaign_id,total_impressions,total_clicks,total_spend,total_conversions,CTR,CPA\n");
            for (Result result : results) {
                writer.write(
                        String.format(Locale.US, "%s,%d,%d,%.2f,%d,%.8f,%s\n",
                                result.id, result.totalImpressions.get(),
                                result.totalClicks.get(), result.x100TotalSpend.get() / 100.0,
                                result.totalConversions.get(), result.getCtr(),
                                result.getCpa() != null ? String.format(Locale.US, "%.8f", result.getCpa()) : "null"
                        )
                );
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static class ProcessThread extends Thread {

        public int index;

        public long offset;
        public long limit;

        public FileChannel channel;

        public MappedByteBuffer buffer;

        private int bufferOffset = 0;

        public MappedByteBuffer nextBuffer;

        public boolean done = false;

        public boolean metrics = false;

        public ProcessThread(long offset, long limit, FileChannel channel) {
            this.offset = offset;
            this.limit = limit;
            this.channel = channel;
        }

        @Override
        public void run() {
            byte[] batchBuffer = new byte[BATCH_BUFFER];
            byte[] charBuffer = new byte[20];
            ByteArrayWrapper bytesWrapper = new ByteArrayWrapper();
            ReadBytesContext readBytesContext = new ReadBytesContext();

            try {
                long startLoad = System.currentTimeMillis();
                buffer.load();
                if (metrics)
                    System.out.printf("Thread %d load buffer time %d ms \n", index, System.currentTimeMillis() - startLoad);

                long startProcess = System.currentTimeMillis();
                if (index != 0) {
                    bypassUntil('\n');
                }

                int impressions = 0, clicks = 0, x100Spend = 0, conversions = 0;
                Calculating calculating = Calculating.ID;

                outer:
                while (bufferOffset < limit) {
                    if (readBytesContext.srcOffset >= batchBuffer.length || readBytesContext.srcOffset == 0) {
                        int remaining = buffer.remaining();
                        if (remaining == 0) break;

                        if (remaining < batchBuffer.length) {
                            batchBuffer = new byte[remaining];
                        }
                        buffer.get(batchBuffer);
                        bufferOffset += batchBuffer.length;

                        readBytesContext.src = batchBuffer;
                        readBytesContext.srcOffset = 0;
                        readBytesContext.dst = charBuffer;
                    }
                    int x = 0;

                    while (readBytesContext.srcOffset < batchBuffer.length) {
                        switch (calculating) {
                            case ID: {
                                Utils.readLineUntil(readBytesContext, ',');
                                if (readBytesContext.foundLineBreak) continue;
                                if (!readBytesContext.foundDelimiter) continue outer;
                                Arrays.fill(bytesWrapper.bytes, (byte) '\0');
                                System.arraycopy(charBuffer, 0, bytesWrapper.bytes, 0, readBytesContext.dstOffset);
                                readBytesContext.srcOffset++;
                                readBytesContext.dstOffset = 0;
                            }
                            case BYPASS: {
                                calculating = Calculating.BYPASS;
                                Utils.bypassInLineUntil(readBytesContext, ',');
                                if (readBytesContext.foundLineBreak) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                                if (!readBytesContext.foundDelimiter) continue outer;
                                readBytesContext.srcOffset++;
                                readBytesContext.dstOffset = 0;
                            }
                            case IMPRESSION: {
                                calculating = Calculating.IMPRESSION;
                                Utils.readLineUntil(readBytesContext, ',');
                                if (readBytesContext.foundLineBreak) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                                if (!readBytesContext.foundDelimiter) continue outer;
                                setAfterRead(charBuffer, readBytesContext);
                                impressions = Utils.convertToInt(charBuffer);
                                if (impressions == -1) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                            }
                            case CLICK: {
                                calculating = Calculating.CLICK;
                                Utils.readLineUntil(readBytesContext, ',');
                                if (readBytesContext.foundLineBreak) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                                if (!readBytesContext.foundDelimiter) continue outer;
                                setAfterRead(charBuffer, readBytesContext);
                                clicks = Utils.convertToInt(charBuffer);
                                if (impressions == -1) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                            }
                            case SPEND: {
                                calculating = Calculating.SPEND;
                                Utils.readLineUntil(readBytesContext, ',');
                                if (readBytesContext.foundLineBreak) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                                if (!readBytesContext.foundDelimiter) continue outer;
                                setAfterRead(charBuffer, readBytesContext);
                                x100Spend = Utils.convertToX100(charBuffer);
                                if (impressions == -1) {
                                    calculating = Calculating.ID;
                                    continue;
                                }
                            }
                            case CONVERSION: {
                                calculating = Calculating.CONVERSION;
                                Utils.readLineUntil(readBytesContext, '\n');
                                if (!readBytesContext.foundDelimiter) continue outer;
                                setAfterRead(charBuffer, readBytesContext);
                                conversions = Utils.convertToInt(charBuffer);
                                calculating = Calculating.ID;
                                if (conversions == -1) {
                                    continue;
                                }
                            }
                        }

                        Result result = RESULT_MAP.get(bytesWrapper);
                        if (result == null)
                            result = RESULT_MAP.computeIfAbsent(
                                    ByteArrayWrapper.clone(bytesWrapper), byteArrayWrapper -> new Result()
                            );
                        result.totalImpressions.addAndGet(impressions);
                        result.totalClicks.addAndGet(clicks);
                        result.x100TotalSpend.addAndGet(x100Spend);
                        result.totalConversions.addAndGet(conversions);
                    }
                }

                if (nextBuffer != null) {
                    boolean foundDelimiter = readBytesContext.foundDelimiter;
                    boolean success = true;

                    readBytesContext.srcOffset = 0;
                    readBytesContext.dstOffset = foundDelimiter ? 0 : readBytesContext.dstOffset;

                    switch (calculating) {
                        case ID: {
                            Utils.readLineUntil(readBytesContext, nextBuffer, ',');
                            if (!readBytesContext.foundDelimiter || readBytesContext.foundLineBreak) success = false;
                            Arrays.fill(bytesWrapper.bytes, (byte) '\0');
                            System.arraycopy(charBuffer, 0, bytesWrapper.bytes, 0, readBytesContext.dstOffset);
                            readBytesContext.srcOffset++;
                            readBytesContext.dstOffset = 0;
                        }
                        case BYPASS: {
                            Utils.bypassInLineUntil(readBytesContext, nextBuffer, ',');
                            if (!readBytesContext.foundDelimiter || readBytesContext.foundLineBreak) success = false;
                            readBytesContext.srcOffset++;
                            readBytesContext.dstOffset = 0;
                        }
                        case IMPRESSION: {
                            Utils.readLineUntil(readBytesContext, nextBuffer, ',');
                            if (!readBytesContext.foundDelimiter || readBytesContext.foundLineBreak) success = false;
                            setAfterRead(charBuffer, readBytesContext);
                            impressions = Utils.convertToInt(charBuffer);
                            if (impressions == -1) success = false;
                        }
                        case CLICK: {
                            Utils.readLineUntil(readBytesContext, nextBuffer, ',');
                            if (!readBytesContext.foundDelimiter || readBytesContext.foundLineBreak) success = false;
                            setAfterRead(charBuffer, readBytesContext);
                            clicks = Utils.convertToInt(charBuffer);
                            if (impressions == -1) success = false;
                        }
                        case SPEND: {
                            Utils.readLineUntil(readBytesContext, nextBuffer, ',');
                            if (!readBytesContext.foundDelimiter || readBytesContext.foundLineBreak) success = false;
                            setAfterRead(charBuffer, readBytesContext);
                            x100Spend = Utils.convertToX100(charBuffer);
                            if (impressions == -1) success = false;
                        }
                        case CONVERSION: {
                            Utils.readLineUntil(readBytesContext, nextBuffer, '\n');
                            if (!readBytesContext.foundDelimiter) success = false;
                            setAfterRead(charBuffer, readBytesContext);
                            conversions = Utils.convertToInt(charBuffer);
                            if (conversions == -1) success = false;
                        }
                    }

                    if (success) {
                        Result result = RESULT_MAP.get(bytesWrapper);
                        if (result == null)
                            result = RESULT_MAP.computeIfAbsent(
                                    ByteArrayWrapper.clone(bytesWrapper), byteArrayWrapper -> new Result()
                            );
                        result.totalImpressions.addAndGet(impressions);
                        result.totalClicks.addAndGet(clicks);
                        result.x100TotalSpend.addAndGet(x100Spend);
                        result.totalConversions.addAndGet(conversions);
                    } else {
                        System.out.println("Have error in next buffer");
                    }
                }

                done = true;
                if (metrics)
                    System.out.printf("Thread %d process time %d ms \n", index, System.currentTimeMillis() - startProcess);
            } catch (Exception e) {
                System.out.println("Error at thread index " + index);
                e.printStackTrace();

                done = true;
            }
        }

        public void bypassUntil(char delimiter) {
            byte b;
            while (bufferOffset < limit) {
                b = buffer.get();
                bufferOffset++;
                if (b == delimiter) break;
            }
        }
    }

    private static void setAfterRead(byte[] charBuffer, ReadBytesContext readBytesContext) {
        if (readBytesContext.dstOffset < charBuffer.length) charBuffer[readBytesContext.dstOffset] = '\0';
        readBytesContext.srcOffset++;
        readBytesContext.dstOffset = 0;
    }
}
