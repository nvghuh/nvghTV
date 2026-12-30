package tv.nvgh;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

class Td {
    interface Reply { void accept(JSONObject value); }
    volatile Reply fileListener;
    final BlockingQueue<Download> downloads = new LinkedBlockingQueue<>();
    final List<Long> forgotten = new ArrayList<>();
    final List<String> sent = new ArrayList<>();
    long id;
    static JSONObject q(String type,Object...args) {
        JSONObject o = new JSONObject().put("@type",type);
        for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);
        return o;
    }
    void send(JSONObject o,Reply cb) { sent.add(o.getString("@type")); }
    void forget(long n) { forgotten.add(n); }
    long request(JSONObject req,Reply reply) {
        downloads.add(new Download(++id,req,reply));
        return id;
    }
    static class Download {
        final long id, base, count;
        final Reply reply;
        Download(long id, JSONObject req, Reply cb) {
            this.id=id;
            base=req.getLong("offset");
            count=req.getLong("limit");
            reply=cb;
            assert req.getString("@type").equals("downloadFile");
            assert req.getBoolean("synchronous");
            assert req.getInt("priority")==32;
            assert base%524288==0 && count>0 && count<=2097152;
        }
    }
}

public class ReadTest {
    static final int MIB = 1024*1024;
    final byte[] source = new byte[24*MIB+123];
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final File temp;
    final Td td = new Td();
    final Stream stream = new Stream(td,1,source.length,120);

    ReadTest() throws Exception {
        temp=File.createTempFile("video",".tmp");
        temp.deleteOnExit();
        new Random(11).nextBytes(source);
        try(FileOutputStream file=new FileOutputStream(temp)){file.write(source);}
    }

    Future<Integer> read(int pos, int len) {
        return worker.submit(()->{
            byte[] buf = new byte[len+2];
            int n=stream.readAt(pos,buf,2,len);
            for(int i=0;i<n;i++)assert buf[i+2]==source[pos+i];
            return n;
        });
    }

    Td.Download take() throws Exception {
        Td.Download req=td.downloads.poll(2,TimeUnit.SECONDS);
        assert req!=null : "missing download";
        assert req.base+req.count<=source.length;
        return req;
    }

    JSONObject file(long start,long count) {
        return Td.q("file","id",1,"local",Td.q("localFile","path",temp.getAbsolutePath(),
            "download_offset",start,"downloaded_prefix_size",count,
            "downloaded_size",source.length,"is_downloading_completed",false));
    }

    void test() throws Exception {
        Future<Integer> first=read(0,8192);
        Td.Download open=take();
        assert open.base==0 && open.count==MIB/2;
        td.fileListener.accept(file(5*MIB,30000));
        assert !first.isDone();
        td.fileListener.accept(file(0,4096));
        assert first.get(2,TimeUnit.SECONDS)==4096;
        open.reply.accept(file(0,open.count));
        // The next two requests must exist BEFORE the decoder asks for these bytes.
        Td.Download next=take();
        assert next.base==MIB/2;
        next.reply.accept(file(next.base,next.count));
        Td.Download third=take();
        assert third.base==MIB+MIB/2;
        third.reply.accept(file(third.base,third.count));
        Td.Download fourth=take();
        assert fourth.base==2*MIB+MIB/2;
        fourth.reply.accept(file(fourth.base,fourth.count));
        assert td.downloads.isEmpty() : "prefetch must be bounded";
        assert stream.bufferedFraction()>.15f && stream.bufferedFraction()<.25f;
        long before=td.id;
        // Hold all subsequent network replies. Cross old and new window boundaries.
        for(int pos=0;pos<4*MIB;pos+=65536)
            assert read(pos,65536).get(2,TimeUnit.SECONDS)==65536;
        assert td.id==before+1 : "more than one download in flight";
        Td.Download stale=take();
        int tail=source.length-3;
        Future<Integer> jump=read(tail,8192);
        Td.Download last=take();
        assert last.base==24*MIB;
        assert td.forgotten.contains(stale.id);
        stale.reply.accept(file(stale.base,stale.count));
        assert !jump.isDone();
        last.reply.accept(file(last.base,last.count));
        assert jump.get(2,TimeUnit.SECONDS)==3;
        assert read(source.length,128).get()==-1;
        assert read(123,44).get()==44;
        assert td.downloads.isEmpty() : "resume should use existing cache";
        assert read(MIB,44).get()==44;
        Td.Download resumed=take();
        assert resumed.base==stale.base;
        // A sparse file must not be read in a gap. Retry one failed transfer.
        Future<Integer> gap=read(14*MIB,8192);
        Td.Download fail=take();
        fail.reply.accept(Td.q("error","code",500));
        Td.Download retry=take();
        assert !gap.isDone() && retry.base==14*MIB;
        retry.reply.accept(file(retry.base,retry.count));
        assert gap.get(2,TimeUnit.SECONDS)==8192;
        take();
        Future<Integer> pending=read(22*MIB,128);
        take();
        stream.close();
        stream.close();
        assert pending.get(2,TimeUnit.SECONDS)==-1;
        assert read(4,128).get()==-1;
        assert td.fileListener==null;
        assert td.sent.equals(Arrays.asList("cancelDownloadFile","deleteFile"));
        System.out.println("OK: partial prefixes, bounded read-ahead, 4 MiB without network replies, seek, stale replies, retry, EOF and close");
    }

    public static void main(String[] args) throws Exception {
        ReadTest t=new ReadTest();
        try { t.test(); }
        finally { t.stream.close(); t.worker.shutdownNow(); }
    }
}
