package com.physicaldestroydeform.stress;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import static com.physicaldestroydeform.stress.StressReservationJournal.*;

/** One atomic file for both projections. Payloads include original incarnation, settings and apply IDs. */
final class CommitOutbox {
    private final Path dir;
    private final Deque<Path> pending=new ArrayDeque<>();
    private long bytes;
    CommitOutbox(Path dir)throws IOException{
        this.dir=dir;Files.createDirectories(dir);
        try(var files=Files.list(dir)){
            for(Path p:files.filter(x->x.toString().endsWith(".pair")).limit(MAX_RECORDS+1L).sorted().toList()){
                long size=Files.size(p);
                check(size);pending.add(p);bytes+=size;
            }
        }
    }
    private void check(long size)throws IOException{
        if(size<1||size>2L*MAX_RECORD_BYTES+16||bytes+size>128L*1024*1024||pending.size()>=MAX_RECORDS)
            throw new IOException("commit outbox limit");
    }
    Path stage(List<Reservation> sides)throws IOException{
        if(sides.isEmpty()||sides.size()>2)throw new IllegalArgumentException("side count");
        Path temp=Files.createTempFile(dir,"offer-",".tmp");
        try{
            try(var channel=FileChannel.open(temp,StandardOpenOption.WRITE);
                var out=new DataOutputStream(java.nio.channels.Channels.newOutputStream(channel))){
                out.writeInt(sides.size());
                for(var r:sides){
                    byte[] data=encode(new Entry(r,Phase.RESERVED,List.of(),null,"RESERVED"));
                    out.writeInt(data.length);out.write(data);
                }
                out.flush();check(channel.size());channel.force(true);
            }
            long size=Files.size(temp);
            Path dest=dir.resolve(UUID.randomUUID()+".pair");
            Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE);
            pending.add(dest);bytes+=size;forceDirectory(dir);return dest;
        }finally{Files.deleteIfExists(temp);}
    }
    List<Reservation> read(Path p)throws IOException{
        var list=new ArrayList<Reservation>();
        try(var in=new DataInputStream(Files.newInputStream(p))){
            int count=in.readInt();if(count<1||count>2)throw new IOException("bad side count");
            while(count-->0){
                int n=in.readInt();if(n<16||n>MAX_RECORD_BYTES)throw new IOException("bad side length");
                byte[] data=new byte[n];in.readFully(data);
                Entry e=decode(data);if(e.phase()!=Phase.RESERVED)throw new IOException("invalid prepared entry");
                list.add(e.reservation());
            }
            if(in.read()!=-1)throw new IOException("trailing outbox data");
        }
        return List.copyOf(list);
    }
    Path next(){Path p=pending.poll();if(p!=null)pending.addLast(p);return p;}
    void finish(Path p)throws IOException{
        long size=Files.size(p);Files.delete(p);pending.remove(p);bytes-=size;forceDirectory(dir);
    }
}
