// Basic TSP implementation: Greedy + 2-Opt
// https://en.wikipedia.org/wiki/Travelling_salesman_problem
// https://en.wikipedia.org/wiki/2-opt

package processing.embroider;
import processing.core.*;
import java.util.*; 


public class PEmbroiderTSP {
	public static final String logPrefix = "[PEmbroider Optimize] ";
	public static boolean silent = false;
	
	public static class Edge{
		int i0; //index
		int i1;
		boolean r0; //left or right?
		boolean r1;
		float d; //distance
		PVector p0;
		PVector p1;
	}
	public static Edge reverseEdge(Edge e1){
		Edge e2 = new Edge();
		e2.i0 = e1.i1;
		e2.i1 = e1.i0;
		e2.r0 = e1.r1;
		e2.r1 = e1.r0;
		e2.p0 = e1.p1;
		e2.p1 = e1.p0;
		e2.d = e1.d;
		return e2;
	}
	public static void reverseEdges(List<Edge> edges){
		  Collections.reverse(edges);
		  for (int i = 0; i < edges.size(); i++){
		    edges.set(i,reverseEdge(edges.get(i)));
		  }
	}
	private static void log(String x) {
		if (!silent) {
			System.out.println(logPrefix+x);
		}
	}
	
	public static ArrayList<Edge> NN(ArrayList<ArrayList<PVector>> polylines, int i0){

		ArrayList<Edge> edges = new ArrayList<Edge>();
		
		boolean r0 = true;
		PVector p = polylines.get(i0).get(polylines.get(i0).size()-1);
		boolean[] mask = new boolean[polylines.size()];
		
		for (int i = 0; i < mask.length; i++){
			mask[i] = true;
		}
		mask[i0]=false;
		

		while (edges.size() < polylines.size()-1){
			int minI = -1;
			float minD = Float.POSITIVE_INFINITY;
			boolean minR = false;
			PVector minP = new PVector();
			PVector minQ = new PVector();
			for (int i = 0; i < polylines.size(); i++){
				if (!mask[i]){
					continue;
				}
				PVector q0 = polylines.get(i).get(0);
				PVector q1 = polylines.get(i).get(polylines.get(i).size()-1);
				float d0 = q0.dist(p);
				if (minI == -1 || d0 < minD){
					minI = i;
					minD = d0;
					minR = false;
					minP = q0;
					minQ = q1;
				}
				float d1 = q1.dist(p);
				if (d1 < minD){
					minI = i;
					minD = d1;
					minR = true;
					minP = q1;
					minQ = q0;
				}
			}
			Edge e = new Edge();
			e.i0 = i0;
			e.i1 = minI;
			e.r0 = r0;
			e.r1 = minR;
			e.p0 = p;
			e.p1 = minP;
			e.d = minD;
			mask[minI] = false;
			edges.add(e);
			p = minQ;
			i0 = minI;
			r0 = !minR;
		}

		return edges;
	}


	/** Whether the bounding boxes of two edges overlap. Most don't, and this is much faster than looking for the intersection */
	private static boolean mayCross(Edge e0, Edge e1) {
		return Math.min(e0.p0.x,e0.p1.x) <= Math.max(e1.p0.x,e1.p1.x) && Math.min(e1.p0.x,e1.p1.x) <= Math.max(e0.p0.x,e0.p1.x)
			&& Math.min(e0.p0.y,e0.p1.y) <= Math.max(e1.p0.y,e1.p1.y) && Math.min(e1.p0.y,e1.p1.y) <= Math.max(e0.p0.y,e0.p1.y);
	}

	public static void opt2(ArrayList<Edge> edges, int maxIter){
		int it = 0;
		while (it < maxIter){
			it ++;
			boolean change = false;
			for (int i = 0; i < edges.size(); i++){
				for (int j = i+1; j < edges.size(); j++){
					Edge e0 = edges.get(i);
					Edge e1 = edges.get(j);
					if (mayCross(e0,e1) && PEmbroiderGraphics.segmentIntersect3D( e0.p0, e0.p1,e1.p0, e1.p1) != null){
						Edge f0 = new Edge();
						Edge f1 = new Edge();

						f0.i0 = e0.i0;
						f0.r0 = e0.r0;
						f0.p0 = e0.p0;

						f0.i1 = e1.i0;
						f0.r1 = e1.r0;
						f0.p1 = e1.p0;

						f1.i0 = e0.i1;
						f1.r0 = e0.r1;
						f1.p0 = e0.p1;

						f1.i1 = e1.i1;
						f1.r1 = e1.r1;
						f1.p1 = e1.p1;

						f0.d = f0.p0.dist(f0.p1);
						f1.d = f1.p0.dist(f1.p1);

						edges.set(i,f0);
						edges.set(j,f1);

						reverseEdges(edges.subList(i+1, j));
						change = true;

					}
				}
			}
			if (!change){
				break;
			}
		}
	}
	
	public static float sumLength(ArrayList<Edge> edges) {
		float l = 0;
		for (int i = 0; i < edges.size(); i++) {
			l += edges.get(i).d;
		}
		return l;
	
	}
	public static float sumLengthPolylines(ArrayList<ArrayList<PVector>> polylines) {
		float l = 0;
		for (int i = 1; i < polylines.size(); i++) {
			if (polylines.get(i-1).size() > 0 && polylines.get(i).size() > 0) {
				l += polylines.get(i-1).get(polylines.get(i-1).size()-1).dist(polylines.get(i).get(0));
			}
		}
		return l;
	
	}
	
	public static ArrayList<ArrayList<PVector>> solve(ArrayList<ArrayList<PVector>> polylines) {
		return solve(polylines,5,999);
	}
	
	/** Order polylines to shorten the connections between them. Empty polylines are left out.
	 *  The input is not modified: polylines that should be stitched backwards are returned as reversed copies.
	 *  
	 *  @param polylines the polylines
	 *  @param trials    number of starting points to try. With 0, the order is not changed
	 *  @param maxIter   maximum number of iterations to run 2-Opt
	 *  @return          every non-empty polyline, in the new order
	 */
	public static ArrayList<ArrayList<PVector>> solve(ArrayList<ArrayList<PVector>> polylines, int trials, int maxIter) {
		ArrayList<ArrayList<PVector>> result = new ArrayList<ArrayList<PVector>>();
		for (Visit v : findRoute(polylines,trials,maxIter)) {
			result.add(v.apply(polylines));
		}
		return result;
	}
	
	/** A polyline's place in the route: which one it is, and whether it is stitched backwards */
	static class Visit{
		final int index;
		final boolean reversed;
		Visit(int _index, boolean _reversed){
			index = _index;
			reversed = _reversed;
		}
		ArrayList<PVector> apply(ArrayList<ArrayList<PVector>> polylines) {
			ArrayList<PVector> p = polylines.get(index);
			if (reversed) {
				p = new ArrayList<PVector>(p);
				Collections.reverse(p);
			}
			return p;
		}
	}
	
	/** Same as solve(3), but returns indices, so that data that belongs to the polylines can be reordered too */
	static ArrayList<Visit> findRoute(ArrayList<ArrayList<PVector>> polylines, int trials, int maxIter) {

		ArrayList<Visit> route = new ArrayList<Visit>();
		ArrayList<ArrayList<PVector>> polylines2 = new ArrayList<ArrayList<PVector>>();
		ArrayList<Integer> indices = new ArrayList<Integer>();
		for (int i = 0; i < polylines.size(); i++) {
			if (polylines.get(i).size() > 0) {
				polylines2.add(polylines.get(i));
				indices.add(i);
			}
		}
		if (polylines2.size() < 2 || trials <= 0) {
			for (int i : indices) {
				route.add(new Visit(i,false));
			}
			return route;
		}
		log("Input:"+sumLengthPolylines(polylines2));
		
		int yam = 0;
		int xam = 0;
		float ymin = Float.POSITIVE_INFINITY;
		float xmin = Float.POSITIVE_INFINITY;
		for (int i = 0; i < polylines2.size(); i++) {
			ArrayList<PVector> poly = polylines2.get(i);
			for (PVector p : new PVector[] {poly.get(0),poly.get(poly.size()-1)}) {
				if (p.y < ymin) {
					yam = i;
					ymin = p.y;
				}
				if (p.x < xmin) {
					xam = i;
					xmin = p.x;
				}
			}
		}
		
		float minL = Float.POSITIVE_INFINITY;
		ArrayList<Edge> minE = null;
		for (int i = 0; i < trials; i++) {
			int b = 0;
			if (i == 0) {
				b = 0;
			}else if (i == 1) {
				b = yam;
			}else if (i == 2) {
				b = xam;
			}else {
				b = (int)(Math.random()*polylines2.size());
			}
			
			ArrayList<Edge> edges = NN(polylines2,b);

			float l0 = sumLength(edges);

			opt2(edges,maxIter);

			float l1 = sumLength(edges);

			log("Trial:"+i+"\tNN:"+l0+"\t2-Opt:"+l1);
			if (minE == null || l1 < minL) {
				minL = l1;
				minE = edges;
			}
		}
		log("Final:"+minL);

		// NN and opt2 both keep the edges in the order that they are travelled.
		// r0 and r1 are true at the end of a polyline, and false at its start
		route.add(new Visit(indices.get(minE.get(0).i0),!minE.get(0).r0));
		for (Edge e : minE) {
			route.add(new Visit(indices.get(e.i1),e.r1));
		}
		return route;
	}

}
