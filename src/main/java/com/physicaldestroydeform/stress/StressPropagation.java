package com.physicaldestroydeform.stress;

import com.physicaldestroydeform.BlockDamageState;
import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.MaterialProperties;
import com.physicaldestroydeform.diagnostics.LogSelection;
import java.util.*;

/** IDS 1.0.8 §§8,24.5. Pure, bounded Q transfer; never mints Credit or calls G(F).
 * Run on the server thread against a loaded-only owner-local graph. No world writes.
 */
public final class StressPropagation {
    public static final String REVISION="PDD-1.0.8/Q-STRESS-2";
    // Both sides of a propagated Grant may project into the same Plot service.
    // This is a source-root bound, NOT an increase to derived node or tick budgets.
    public static final int MAX_ROOTS=2*com.physicaldestroydeform.collision.ForcePropagation.MAX_NODES_PER_SIDE;
    /** {@code rootResponse}: S1 first-wave receiver response. {@code parcelMerge}: S2
     * (stabilizerFix, IDS 1.0.13 §43.11) re-routes a share that would re-enter a planned
     * node to the parent's unvisited receivers once, instead of closing it as a loop. */
    public record Policy(int maxDepth,int maxNodes,int maxNodesPerTick,double minQ,long ttlTicks,boolean rootResponse,boolean parcelMerge,boolean rootBoundary) {
        // Old callers and old durable reservations retain S0.
        public Policy(int maxDepth,int maxNodes,int maxNodesPerTick,double minQ,long ttlTicks){
            this(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,false,false);
        }
        public Policy(int maxDepth,int maxNodes,int maxNodesPerTick,double minQ,long ttlTicks,boolean rootResponse){
            this(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,rootResponse,false);
        }
        public Policy(int maxDepth,int maxNodes,int maxNodesPerTick,double minQ,long ttlTicks,boolean rootResponse,boolean parcelMerge){
            this(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,rootResponse,parcelMerge,false);
        }
        public Policy withRootBoundary(boolean enabled){return new Policy(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,rootResponse,parcelMerge,enabled);}
        public Policy withRootResponse(boolean enabled){return new Policy(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,enabled,parcelMerge,rootBoundary);}
        public Policy withParcelMerge(boolean enabled){return new Policy(maxDepth,maxNodes,maxNodesPerTick,minQ,ttlTicks,rootResponse,enabled,rootBoundary);}
        public Policy {
            if(maxDepth<1||maxDepth>16||maxNodes<1||maxNodes>4096
                    ||maxNodesPerTick<1||maxNodesPerTick>4096||!Double.isFinite(minQ)
                    ||minQ<1.0/256||ttlTicks<1||ttlTicks>72000||rootBoundary&&(!rootResponse||!parcelMerge))
                throw new IllegalArgumentException("invalid bounded stress policy");
        }
        public static Policy defaults(){return new Policy(4,128,512,1.0/256,1200);}
        public String label(){return (rootResponse?"S1":"S0")+(parcelMerge?"+S2_PARCEL":"")+(rootBoundary?"+ROOT_BOUNDARY":"");}
    }
    /** Owner includes dimension, owner space, UUID and generation, never runtime body ID. */
    public record Cell(String owner,int x,int y,int z) implements Comparable<Cell> {
        public Cell {if(owner==null||owner.isBlank())throw new IllegalArgumentException("missing owner");}
        public Cell offset(int dx,int dy,int dz){
            return new Cell(owner,Math.addExact(x,dx),Math.addExact(y,dy),Math.addExact(z,dz));
        }
        @Override public int compareTo(Cell b){
            int c=owner.compareTo(b.owner);if(c!=0)return c;
            c=Integer.compare(x,b.x);if(c!=0)return c;
            c=Integer.compare(y,b.y);return c!=0?c:Integer.compare(z,b.z);
        }
    }
    public record Node(Cell cell,String fingerprint,String incarnation,MaterialProperties material,String materialRevision) {
        public Node(Cell cell,String fingerprint,String incarnation,MaterialProperties material){this(cell,fingerprint,incarnation,material,"");}
        public Node {
            Objects.requireNonNull(cell);Objects.requireNonNull(material);
            if(fingerprint==null||fingerprint.isBlank()||incarnation==null||incarnation.isBlank()||materialRevision==null||materialRevision.length()>128)
                throw new IllegalArgumentException("unverified stress node");
        }
    }
    public enum State { SOLID, EMPTY, UNAVAILABLE, DENIED }
    public record Probe(State state,Node node) {
        private static final Probe EMPTY=new Probe(State.EMPTY,null),UNAVAILABLE=new Probe(State.UNAVAILABLE,null),
                DENIED=new Probe(State.DENIED,null);
        public Probe {
            Objects.requireNonNull(state);
            if((state==State.SOLID)!=(node!=null))throw new IllegalArgumentException("invalid probe");
        }
        public static Probe solid(Node node){return new Probe(State.SOLID,node);}
        public static Probe empty(){return EMPTY;}
        public static Probe unavailable(){return UNAVAILABLE;}
        public static Probe denied(){return DENIED;}
    }
    @FunctionalInterface public interface Graph { Probe read(Cell cell); }
    /** Caller supplies a validated owner-local normal only. Null means unbiased propagation. */
    public record Direction(double x,double y,double z) {
        public Direction {
            double n=Math.sqrt(x*x+y*y+z*z);
            if(!Double.isFinite(n)||n<1e-12)throw new IllegalArgumentException("invalid direction");
            if(Math.abs(n-1)>1e-12){x/=n;y/=n;z/=n;}
        }
        double weight(int[] d){return Math.max(0,x*d[0]+y*d[1]+z*d[2]);}
    }
    /** q is ONLY the source plan's already self-damped stress reservation. */
    public record Seed(Node node,double q,Direction direction) {
        public Seed {Objects.requireNonNull(node);validQ(q);}
    }
    public record PlannedNode(Node node,int depth,double incomingQ,DamageModel.Plan plan) {}
    public enum Unused { LOOP_OR_LATE_UNUSED, BELOW_MIN_Q, NO_NEIGHBOR, DENIED,
        STALE_NODE, DEPTH_TTL, NODE_CAP_TTL, UNAVAILABLE_TTL, STOPPED }
    /** Diagnostic-only: never serialized as an ordinal or used to allocate Q. */
    public enum UnusedDetail { ROOT_REENTRY, EARLIER_DEPTH_REENTRY, SAME_LEVEL_BACKEDGE, LATE_ARRIVAL,
        BELOW_MIN_Q, NO_NEIGHBOR, DENIED_SINK, STALE_NODE, DEPTH_CAP, NODE_CAP, UNAVAILABLE_TTL, STOPPED }
    public record Ledger(double reservedQ,double absorbedQ,double directQ,double plasticUnusedQ,
                         double unusedQ,double pendingQ,int uniqueNodes,boolean finished,
                         Map<Unused,Double> reasons) {
        public Ledger {reasons=Map.copyOf(reasons);}
        public double accountedQ(){return absorbedQ+directQ+plasticUnusedQ+unusedQ+pendingQ;}
    }
    private record Arrival(Node expected,double q,Direction direction,boolean ambiguous) {
        Arrival merge(Arrival b){
            // Changed identity cannot be merged into a later replacement block.
            if(!expected.equals(b.expected))throw new IllegalStateException("stress snapshot changed");
            boolean conflict=ambiguous||b.ambiguous||!Objects.equals(direction,b.direction);
            return new Arrival(expected,q+b.q,conflict?null:direction,conflict);
        }
    }
    private record Edge(Node node,State state,double weight) {}
    private record RootOutcome(List<Edge> edges,Unused reason) {}
    private static final int[][] FACES={{-1,0,0},{0,-1,0},{0,0,-1},{0,0,1},{0,1,0},{1,0,0}};
    private StressPropagation(){}
    private static void validQ(double q){if(!Double.isFinite(q)||q<0)throw new IllegalArgumentException("invalid Q");}

    /** A level barrier prevents an early branch from applying before all same-depth parents merge.
     * Completed nodes may be published as an immutable prefix; persist and validate them before commits.
     */
    public static final class Session {
        private final Policy policy;
        private final DamageModel.Settings damage;
        private final long started;
        private final List<Seed> seeds;
        private final Set<Cell> visited=new HashSet<>();
        private final Map<Cell,Node> emitters=new HashMap<>();
        // Only derived nodes need depth metadata (at most policy.maxNodes).
        private final boolean detailEnabled=LogSelection.enabled(LogSelection.Channel.STRESS);
        private final Map<Cell,Integer> derivedDepth=detailEnabled?new HashMap<>():null;
        private final EnumMap<UnusedDetail,Double> unusedDetail=detailEnabled?new EnumMap<>(UnusedDetail.class):null;
        private int directionFallbacks;
        private final StressParcel.Ledger parcels=new StressParcel.Ledger();
        private double depthDeferred,nodeDeferred;
        private final NavigableMap<Cell,Arrival> frontier=new TreeMap<>(),next=new TreeMap<>();
        private final List<PlannedNode> plans=new ArrayList<>();
        private final EnumMap<Unused,Double> unused=new EnumMap<>(Unused.class);
        private final double reserved;
        // Probe independent roots, then distribute in the original canonical order.
        // A yielded cursor always resumes the same queue head; no Q is published
        // until the full root barrier has been crossed.
        private final Deque<Integer> pendingRoots=new ArrayDeque<>();
        private final Map<Integer,RootOutcome> readyRoots=new HashMap<>();
        private final BitSet triedRoots=new BitSet();
        private int seedIndex,depth=1,nodes;
        private double absorbed,direct,plastic;
        private long lastTick=Long.MIN_VALUE;
        private int usedThisTick;
        private boolean finished;
        private boolean waiting;
        private final boolean sealBounded;
        private double deferred;
        public Session(List<Seed> input,Policy policy,DamageModel.Settings damage,long tick) {
            this(input,policy,damage,tick,false);
        }
        /** Runtime mode seals executable nodes before immutable caps consume the source TTL. */
        public Session(List<Seed> input,Policy policy,DamageModel.Settings damage,long tick,boolean sealBounded) {
            this.sealBounded=sealBounded;
            this.policy=Objects.requireNonNull(policy);this.damage=Objects.requireNonNull(damage);
            if(tick<0||input.isEmpty()||input.size()>MAX_ROOTS)throw new IllegalArgumentException("invalid stress roots");
            started=tick;
            var sorted=new ArrayList<>(input);sorted.sort(Comparator.comparing(s->s.node.cell));
            double total=0;
            for(Seed s:sorted){
                if(policy.rootResponse()?emitters.putIfAbsent(s.node.cell,s.node)!=null:!visited.add(s.node.cell))
                    throw new IllegalArgumentException("duplicate stress seed");
                total+=s.q;
            }
            validQ(total);reserved=total;seeds=List.copyOf(sorted);
            for(int i=0;i<seeds.size();i++)pendingRoots.addLast(i);
        }
        public boolean matchesOrigin(List<Seed> roots,Policy p,DamageModel.Settings d,long tick) {
            // Runtime reservation roots are already canonical; keep the
            // order-independent public check for all other callers.
            if(seeds.equals(roots))return policy.equals(p)&&damage.equals(d)&&started==tick;
            var sorted=new ArrayList<>(roots);sorted.sort(Comparator.comparing(s->s.node.cell));
            return seeds.equals(sorted)&&policy.equals(p)&&damage.equals(d)&&started==tick;
        }
        public int advance(Graph graph,long tick,int allowance) {
            return advance(graph,tick,allowance,true);
        }
        // Runtime cursor verifies at the durable batch boundary instead of
        // rescanning every unprocessed root and frontier for each single probe.
        int advance(Graph graph,long tick,int allowance,boolean verifyEachCall) {
            Objects.requireNonNull(graph);
            if(tick<started||tick<lastTick||allowance<0)throw new IllegalArgumentException("invalid stress clock/budget");
            if(finished)return 0;
            waiting=false;
            if(lastTick!=tick){lastTick=tick;usedThisTick=0;triedRoots.clear();}
            int available=Math.min(allowance,policy.maxNodesPerTick-usedThisTick),used=0;
            boolean expired=tick-started>=policy.ttlTicks;
            // S0 roots are visited at construction; S1 permits only first-wave receiver response.
            while(!pendingRoots.isEmpty()&&used<available){
                int index=pendingRoots.getFirst();
                if(triedRoots.get(index)){waiting=true;break;}
                Seed seed=seeds.get(index);used++;
                RootOutcome outcome=null;
                if(seed.q==0)outcome=new RootOutcome(List.of(),null);
                else {
                    Probe current=checked(graph,seed.node.cell);
                    if(current.state==State.UNAVAILABLE){
                        if(expired)outcome=new RootOutcome(null,Unused.UNAVAILABLE_TTL);
                    }else if(current.state!=State.SOLID||!current.node.equals(seed.node))
                        outcome=new RootOutcome(null,Unused.STALE_NODE);
                    else {
                        List<Edge> edges=edges(graph,seed.node,seed.direction);
                        if(edges!=null)outcome=new RootOutcome(edges,null);
                        else if(expired)outcome=new RootOutcome(null,Unused.UNAVAILABLE_TTL);
                    }
                }
                // No queue mutation until all required reads returned. BudgetEnd
                // may replay the partial operation through StressProbeCursor.
                pendingRoots.removeFirst();
                if(outcome==null){triedRoots.set(index);pendingRoots.addLast(index);}
                else {
                    readyRoots.put(index,outcome);
                    RootOutcome ready;
                    while(!policy.rootBoundary()&&(ready=readyRoots.remove(seedIndex))!=null){
                        Seed canonical=seeds.get(seedIndex++);
                        if(ready.reason!=null)close(ready.reason,canonical.q);
                        else distribute(canonical.node.cell,canonical.q,canonical.direction,ready.edges,frontier,true);
                    }
                }
            }
            if(policy.rootBoundary()&&pendingRoots.isEmpty()&&seedIndex<seeds.size())distributeRootRegions();
            if(!pendingRoots.isEmpty()&&triedRoots.get(pendingRoots.getFirst()))waiting=true;
            while(seedIndex==seeds.size()&&!frontier.isEmpty()&&used<available){
                var entry=frontier.firstEntry();Arrival a=entry.getValue();used++;
                if(depth>policy.maxDepth||nodes>=policy.maxNodes){
                    if(!expired){
                        if(!sealBounded)break;
                        deferred+=a.q;if(depth>policy.maxDepth)depthDeferred+=a.q;else nodeDeferred+=a.q;frontier.pollFirstEntry();continue;
                    }
                    close(depth>policy.maxDepth?Unused.DEPTH_TTL:Unused.NODE_CAP_TTL,a.q);
                    frontier.pollFirstEntry();continue;
                }
                if(a.q<policy.minQ){close(Unused.BELOW_MIN_Q,a.q);frontier.pollFirstEntry();continue;}
                Probe live=checked(graph,entry.getKey());
                if(live.state==State.UNAVAILABLE&&!expired){waiting=true;break;}
                if(live.state!=State.SOLID||!live.node.equals(a.expected)){
                    close(live.state==State.UNAVAILABLE?Unused.UNAVAILABLE_TTL:Unused.STALE_NODE,a.q);
                    frontier.pollFirstEntry();continue;
                }
                List<Edge> edges=edges(graph,a.expected,a.direction);
                if(edges==null&&!expired){waiting=true;break;}
                if(edges==null){close(Unused.UNAVAILABLE_TTL,a.q);frontier.pollFirstEntry();continue;}
                frontier.pollFirstEntry();visited.add(entry.getKey());if(detailEnabled)derivedDepth.put(entry.getKey(),depth);nodes++;
                DamageModel.Plan p=DamageModel.plan(a.q,a.expected.material,new BlockDamageState(),damage);
                plans.add(new PlannedNode(a.expected,depth,a.q,p));
                absorbed+=p.absorbedQ();direct+=p.directQ();plastic+=p.plasticQ();
                if(p.status()==DamageModel.Status.UNBREAKABLE_UNUSED)close(Unused.DENIED,a.q);
                else distribute(a.expected.cell,p.stressQ(),a.direction,edges,next,false);
                // A node already queued at this depth wins over a later-depth arrival.
                // next is filtered at the barrier, including contributions queued before it was visited.
                if(frontier.isEmpty())barrier();
            }
            if(seedIndex==seeds.size()&&frontier.isEmpty()&&!next.isEmpty())barrier();
            finished=seedIndex==seeds.size()&&frontier.isEmpty()&&next.isEmpty();
            usedThisTick+=used;if(verifyEachCall)verify();return used;
        }
        /** Pool only connected, verified roots of this reservation. Interior faces
         * do not consume Q. A disconnected component has its own budget and boundary. */
        private void distributeRootRegions(){
            var valid=new TreeMap<Cell,Integer>();
            for(int i=0;i<seeds.size();i++){
                Seed seed=seeds.get(i);RootOutcome outcome=Objects.requireNonNull(readyRoots.get(i));
                if(outcome.reason!=null)close(outcome.reason,seed.q);
                else if(seed.q>0)valid.put(seed.node.cell,i);
            }
            seedIndex=seeds.size();
            while(!valid.isEmpty()){
                var first=valid.pollFirstEntry();var queue=new ArrayDeque<Integer>();queue.add(first.getValue());
                List<Edge> boundary=new ArrayList<>();double q=0;Direction direction=seeds.get(first.getValue()).direction;
                while(!queue.isEmpty()){
                    int index=queue.removeFirst();Seed seed=seeds.get(index);q+=seed.q;
                    if(!Objects.equals(direction,seed.direction))direction=null;
                    for(Edge edge:readyRoots.get(index).edges){
                        if(edge.node!=null&&emitters.containsKey(edge.node.cell)){
                            Integer other=valid.get(edge.node.cell);
                            if(other!=null&&seeds.get(other).node.equals(edge.node)){valid.remove(edge.node.cell);queue.addLast(other);}
                        }else boundary.add(edge);
                    }
                }
                // Directional weight from the root facing another root is not a sink.
                // If no exterior edge has positive weight, distribute over actual exterior faces.
                if(!boundary.isEmpty()&&boundary.stream().noneMatch(e->e.weight>0)){
                    boundary.replaceAll(e->new Edge(e.node,e.state,1));
                }
                distribute(first.getKey(),q,direction,boundary,frontier,true);
            }
            readyRoots.clear();
        }
        private void barrier(){
            for(var e:next.entrySet()){
                if(visited.contains(e.getKey()))closeLoop(UnusedDetail.LATE_ARRIVAL,e.getValue().q);
                else frontier.put(e.getKey(),e.getValue());
            }
            next.clear();depth++;
        }
        private Probe checked(Graph graph,Cell cell){
            Probe p=Objects.requireNonNull(graph.read(cell),"missing probe");
            if(p.node!=null&&!p.node.cell.equals(cell))throw new IllegalArgumentException("cross-owner or wrong-cell graph response");
            return p;
        }
        private List<Edge> edges(Graph graph,Node parent,Direction direction){
            List<Edge> out=new ArrayList<>(6);double sum=0;
            for(int[] face:FACES){
                Probe p;
                try{p=checked(graph,parent.cell.offset(face[0],face[1],face[2]));}
                catch(ArithmeticException boundary){p=Probe.denied();}
                // No unloaded cell is guessed to be air or used as a newly discovered block.
                if(p.state==State.UNAVAILABLE)return null;
                if(p.state==State.EMPTY)continue;
                double w=direction==null?1:direction.weight(face);
                out.add(new Edge(p.node,p.state,w));sum+=w;
            }
            if(sum==0&&direction!=null){
                if(detailEnabled&&!out.isEmpty())directionFallbacks++;
                List<Edge> equal=new ArrayList<>(out.size());
                for(Edge e:out)equal.add(new Edge(e.node,e.state,1));
                return equal;
            }
            return out;
        }
        private void distribute(Cell source,double q,Direction direction,List<Edge> edges,NavigableMap<Cell,Arrival> output,boolean rootEmission){
            if(q==0)return;
            // A small parent/seed contribution may join other parents at the next
            // level. Apply minQ only when that complete level is processed.
            double weights=edges.stream().mapToDouble(Edge::weight).sum();
            if(weights==0){close(Unused.NO_NEIGHBOR,q);return;}
            double remaining=q,remainingWeight=weights;
            // S2: shares refused only because their receiver is already planned.
            double reentry=0;UnusedDetail reentryWhy=null;
            List<Edge> receivers=policy.parcelMerge()?new ArrayList<>(edges.size()):null;
            for(Edge edge:edges){
                if(edge.weight==0)continue;
                double amount=remainingWeight==edge.weight?remaining:Math.min(remaining,q*(edge.weight/weights));
                remaining-=amount;remainingWeight-=edge.weight;
                if(edge.state==State.DENIED){close(Unused.DENIED,amount);continue;}
                Node emitter=emitters.get(edge.node.cell);
                // Only the first wave may enter an original F target, and only
                // its original identity. Later waves cannot re-enter emitters.
                if(emitter!=null&&policy.rootResponse()&&rootEmission&&!emitter.equals(edge.node)){
                    close(Unused.STALE_NODE,amount);continue;
                }
                if(visited.contains(edge.node.cell)||emitter!=null&&(!policy.rootResponse()||!rootEmission)){
                    int visitedAt=detailEnabled?derivedDepth.getOrDefault(edge.node.cell,0):0;
                    var why=visitedAt==0?UnusedDetail.ROOT_REENTRY:visitedAt==depth?UnusedDetail.SAME_LEVEL_BACKEDGE:UnusedDetail.EARLIER_DEPTH_REENTRY;
                    if(policy.parcelMerge()){reentry+=amount;if(reentryWhy==null)reentryWhy=why;}
                    else closeLoop(why,amount);
                    continue;
                }
                // minQ is tested only AFTER same-depth merging, not independently per incoming edge.
                Arrival arrival=new Arrival(edge.node,amount,direction,false);
                Arrival old=output.get(edge.node.cell);
                if(old!=null&&!old.expected.equals(edge.node)){
                    close(Unused.STALE_NODE,old.q+amount);output.remove(edge.node.cell);
                }else {output.merge(edge.node.cell,arrival,Arrival::merge);if(receivers!=null)receivers.add(edge);}
            }
            if(remaining>0)close(Unused.BELOW_MIN_Q,remaining);
            if(reentry>0)deliverParcels(source,reentry,reentryWhy,direction,receivers,output);
        }
        /** S2: deliver the unspent re-entry share ONCE to this parent's accepted, unvisited
         * receivers (same weights). No receiver: the legacy loop closure. Never recursive. */
        private void deliverParcels(Cell source,double q,UnusedDetail why,Direction direction,List<Edge> receivers,NavigableMap<Cell,Arrival> output){
            double weights=0;
            for(Edge e:receivers)if(output.containsKey(e.node.cell)&&output.get(e.node.cell).expected.equals(e.node))weights+=e.weight;
            if(!(weights>0)){closeLoop(why,q);return;}
            double sent=0;int left=0;
            for(Edge e:receivers)if(output.containsKey(e.node.cell)&&output.get(e.node.cell).expected.equals(e.node))left++;
            for(Edge e:receivers){
                Arrival old=output.get(e.node.cell);
                if(old==null||!old.expected.equals(e.node))continue;
                double amount=--left==0?q-sent:Math.min(q-sent,q*(e.weight/weights));
                if(amount<=0)continue;
                var parcel=new StressParcel(seeds.isEmpty()?"":seeds.getFirst().node.cell.owner(),source,e.node.cell,parcels.nextId(),amount,depth);
                if(!parcels.accept(parcel))throw new IllegalStateException("stress parcel applied twice");
                output.merge(e.node.cell,new Arrival(e.node,amount,direction,false),Arrival::merge);
                sent+=amount;
            }
            if(q-sent>0)closeLoop(why,q-sent);
        }
        private void closeLoop(UnusedDetail why,double q){if(q>0){unused.merge(Unused.LOOP_OR_LATE_UNUSED,q,Double::sum);if(detailEnabled)unusedDetail.merge(why,q,Double::sum);}}
        private void close(Unused why,double q){if(q>0){
            unused.merge(why,q,Double::sum);
            var detail=switch(why){case DENIED->UnusedDetail.DENIED_SINK;case DEPTH_TTL->UnusedDetail.DEPTH_CAP;case NODE_CAP_TTL->UnusedDetail.NODE_CAP;case LOOP_OR_LATE_UNUSED->UnusedDetail.LATE_ARRIVAL;default->UnusedDetail.valueOf(why.name());};
            if(detailEnabled)unusedDetail.merge(detail,q,Double::sum);
        }}
        public Map<UnusedDetail,Double> unusedBreakdown(){return detailEnabled?Map.copyOf(unusedDetail):Map.of();}
        public int directionFallbacks(){return directionFallbacks;}
        /** S2 parcel delivery totals (stabilizerFix); zero for S0/S1. */
        public double parcelDeliveredQ(){return parcels.deliveredQ();}
        public int parcelCount(){return parcels.parcels();}
        public double depthDeferred(){return depthDeferred;}
        public double nodeDeferred(){return nodeDeferred;}
        public Ledger ledger(){
            double pending=deferred;
            for(int i=seedIndex;i<seeds.size();i++)pending+=seeds.get(i).q;
            for(Arrival a:frontier.values())pending+=a.q;
            for(Arrival a:next.values())pending+=a.q;
            return new Ledger(reserved,absorbed,direct,plastic,
                    unused.values().stream().mapToDouble(Double::doubleValue).sum(),pending,nodes,finished,unused);
        }
        /** Completed nodes already have complete minimum-depth arrivals; future levels cannot alter them. */
        public List<PlannedNode> partialPlans(){return List.copyOf(plans);}
        boolean finished(){return finished;}
        boolean waiting(){return waiting;}
        int plannedNodes(){return plans.size();}
        public List<PlannedNode> plans(){
            if(!finished)throw new IllegalStateException("stress level planning not sealed");
            return List.copyOf(plans);
        }
        int rootsResolved(){return seeds.size()-pendingRoots.size();}
        public boolean rootsExpanded(){return seedIndex==seeds.size();}
        public boolean boundedSealing(){return sealBounded;}
        public void stop(){
            if(finished)return;
            close(Unused.STOPPED,ledger().pendingQ);deferred=0;depthDeferred=0;nodeDeferred=0;seedIndex=seeds.size();pendingRoots.clear();readyRoots.clear();triedRoots.clear();frontier.clear();next.clear();finished=true;verify();
        }
        void verify(){
            Ledger l=ledger();
            if(!Double.isFinite(l.accountedQ())||Math.abs(l.reservedQ-l.accountedQ())>Math.max(1e-8,l.reservedQ*1e-10))
                throw new IllegalStateException("stress Q conservation failed");
        }
    }
}
