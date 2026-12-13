package com.physicaldestroydeform.collision;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;

/** Observations only. Never feed an unsealed record back into a new session's Credit source. */
final class PeakCheckpoint {
    record Row(String key,double force,long tick,long revision,long material,int contacts){}
    private final Path file;
    private Map<String,Row> saved=Map.of();
    PeakCheckpoint(Path dir)throws IOException{
        Files.createDirectories(dir);file=dir.resolve("open-peaks.bin");
    }
    List<Row> recover()throws IOException{
        if(!Files.exists(file))return List.of();
        if(Files.size(file)>16L*1024*1024)throw new IOException("peak file limit");
        var rows=new ArrayList<Row>();
        try(var in=new DataInputStream(Files.newInputStream(file))){
            if(in.readInt()!=0x50444431)throw new IOException("peak version");
            int count=in.readInt();if(count<0||count>16384)throw new IOException("peak count");
            for(int i=0;i<count;i++){
                var row=new Row(in.readUTF(),in.readDouble(),in.readLong(),in.readLong(),in.readLong(),in.readInt());
                if(!Double.isFinite(row.force())||row.force()<=0)throw new IOException("invalid force");
                rows.add(row);
            }
            if(in.read()!=-1)throw new IOException("trailing peak data");
        }
        Files.move(file,file.resolveSibling("previous-unsettled.bin"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        return rows;
    }
    void save(Map<String,Row> current)throws IOException{
        if(saved.equals(current))return;
        if(current.size()>16384)throw new IOException("peak count");
        Path tmp=Files.createTempFile(file.getParent(),"peaks-",".tmp");
        try{
            try(var channel=FileChannel.open(tmp,StandardOpenOption.WRITE);
                var out=new DataOutputStream(new BufferedOutputStream(java.nio.channels.Channels.newOutputStream(channel)))){
                out.writeInt(0x50444431);out.writeInt(current.size());
                for(var r:current.values()){
                    out.writeUTF(r.key());out.writeDouble(r.force());out.writeLong(r.tick());out.writeLong(r.revision());
                    out.writeLong(r.material());out.writeInt(r.contacts());
                }
                out.flush();channel.force(true);
            }
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            saved=Map.copyOf(current);
        }finally{Files.deleteIfExists(tmp);}
    }
}
