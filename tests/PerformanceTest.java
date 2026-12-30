package tv.nvgh;

import java.io.*;
import java.util.Arrays;
import java.util.Random;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** Counts work rather than depending on machine-specific timing thresholds. */
public class PerformanceTest {
    static class CountedFile extends RandomAccessFile {
        int reads;
        long boundary;
        CountedFile(File path) throws IOException { super(path, "r"); }
        @Override public int read(byte[] dst,int off,int len) throws IOException {
            assert getFilePointer()+len<=boundary : "read past verified range";
            reads++;
            return super.read(dst,off,len);
        }
    }

    static void reads() throws Exception {
        File path = File.createTempFile("nvgh-test-", ".tmp");
        byte[] source = new byte[1024*1024], dst = new byte[130000];
        new Random(11).nextBytes(source);
        try {
            try (FileOutputStream file = new FileOutputStream(path)) { file.write(source); }
            CountedFile file = new CountedFile(path);
            try (StreamFile input = new StreamFile(file)) {
                file.boundary = source.length;
                for (int i=0; i<source.length; i+=1024) {
                    assert input.read(i,dst,4,1024,source.length)==1024;
                    for (int j=0; j<1024; j++) assert dst[4+j]==source[i+j];
                }
                assert file.reads==16 : file.reads;
                file.boundary=13333;
                assert input.read(13200,dst,0,500,file.boundary)==133;
                assert input.read(13210,dst,0,100,file.boundary)==100;
                assert file.reads==17;
                assert input.read(13333,dst,0,1,file.boundary)==0;
                assert input.read(999999,dst,0,0,source.length)==0;
                file.boundary=source.length;
                Random random = new Random(81);
                for (int i=0; i<500; i++) {
                    int pos=random.nextInt(source.length), len=1+random.nextInt(dst.length-2);
                    file.boundary = Math.min(source.length, pos+1+random.nextInt(200000));
                    int n=input.read(pos,dst,2,len,file.boundary);
                    assert n==Math.min(len,file.boundary-pos);
                    assert Arrays.equals(source,pos,pos+n,dst,2,2+n);
                }
            }
        } finally { if (!path.delete()) path.deleteOnExit(); }
        System.out.println("OK: 1,024 sequential 1 KiB reads -> 16 file reads, 500 random seeks and range boundaries");
    }

    static void chats() {
        FolderTest.Fake server = new FolderTest.Fake();
        ChatTitles titles = new ChatTitles(server);
        int[] calls={0};
        ChatTitles.Result callback=(name,channel)->{
            assert channel && name.equals("Example");
            calls[0]++;
        };
        for(int i=0;i<20;i++)titles.get(7,callback);
        assert server.pending.size()==1;
        JSONObject chat=q("chat","title","Example","type",q("chatTypeSupergroup","is_channel",true));
        server.answer(chat);
        titles.get(7,callback);
        assert calls[0]==21 && server.pending.isEmpty();
        titles.get(8,callback);
        titles.clear();
        titles.get(8,callback);
        server.answer(chat);
        assert calls[0]==21;
        server.answer(chat);
        assert calls[0]==22;
        titles.get(9,(name,channel)->{assert name.isEmpty()&&!channel;});
        server.answer(q("error"));
        titles.get(9,callback);
        server.answer(chat);
        assert calls[0]==23;
    }

    static void posters() {
        JSONObject media=q("video","duration",10,"file_name","fallback.mp4",
                "video",q("file","id",99,"size",5000000000L),
                "thumbnail",q("thumbnail","file",q("file","id",3,"local",
                    q("localFile","path","demo","is_downloading_completed",true))));
        JSONObject content=q("messageVideo","video",media,
                "caption",q("formattedText","text","  First line\nmore\ntext "));
        JSONObject message=q("message","id",76,"chat_id",-1,"date",123);
        Video video=new Video(message,content);
        assert video.file==99 && video.size==5000000000L && video.seconds==10;
        assert video.key().equals("-1_76") && video.caption.equals("First line");
        assert video.thumbnail==3 && video.localThumbnail.equals("demo");
        content.remove("caption");
        assert new Video(message,content).caption.equals("fallback.mp4");
        assert Video.localPath(q("file","local",q("localFile","path","partial"))).isEmpty();
        assert ImageSampling.sample(320,180,432,242)==1;
        assert ImageSampling.sample(3840,2160,432,242)==8;
        assert ImageSampling.sample(1920,1080,864,484)==2;
        assert ImageSampling.sample(6000,100,432,242)>1;
        assert ImageSampling.sample(-1,-1,432,242)==1;
    }

    static void updates() {
        for(String kind:new String[]{"updateChatFolders","updateAuthorizationState","file","chat",
                "foundMessages","error","updates","authorizationStateReady"})
            assert TdUpdates.needed("{\"@type\":\""+kind+"\"}",false) : kind;
        String file="{\"@type\":\"updateFile\",\"file\":{}}";
        assert !TdUpdates.needed(file,false) && TdUpdates.needed(file,true);
        assert !TdUpdates.needed("{\"@type\":\"updateNewMessage\"}",true);
        assert TdUpdates.needed("{\"@type\":\"updateNewMessage\",\"@extra\":1}",false);
        assert TdUpdates.needed("{ \"@type\": \"updateChatFolders\"}",false);
        assert TdUpdates.needed("{\"@client_id\":1,\"@type\":\"updateFile\"}",true);
    }

    public static void main(String[] args) throws Exception {
        reads(); chats(); posters(); updates();
        System.out.println("OK: shared chat requests, session isolation, card data, sampled images and TDLib update routing");
    }
}
