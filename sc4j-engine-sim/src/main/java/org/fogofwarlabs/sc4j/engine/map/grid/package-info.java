/**
 * Defines how a grid of cells lies over the world plane of a map ({@link org.fogofwarlabs.sc4j.engine.map.grid.GridTopology}): cell counts,
 * the cell that holds a world position, cell centres and corners, neighbours and the rings of cells around a cell. The engine has square cells
 * ({@link org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology}) and diamond cells
 * ({@link org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology}); a map names its topology, and the terrain gives one grid for its tiles
 * and a finer one for its walk cells. {@link org.fogofwarlabs.sc4j.engine.map.grid.CellRange} finds the cells under a world rectangle.
 */
package org.fogofwarlabs.sc4j.engine.map.grid;
