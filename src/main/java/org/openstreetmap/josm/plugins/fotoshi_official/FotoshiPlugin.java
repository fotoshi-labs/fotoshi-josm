// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.event.ActionEvent;
import javax.swing.*;
import org.openstreetmap.josm.actions.JosmAction;
import org.openstreetmap.josm.data.osm.DataSelectionListener;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.data.osm.event.SelectionEventManager;
import org.openstreetmap.josm.gui.*;
import org.openstreetmap.josm.plugins.*;
import org.openstreetmap.josm.tools.Destroyable;

public final class FotoshiPlugin extends Plugin implements Destroyable {
  private PhotoViewer viewer;
  private final JMenuItem menu;
  private final JosmAction activate;
  private final DataSelectionListener selection =
      event -> {
        if (event.getSelection().size() != 1) {
          if (viewer != null) viewer.cancelTaggedSelection();
          return;
        }
        selectObject(event.getSelection().iterator().next());
      };

  private void selectObject(OsmPrimitive primitive) {
    if (viewer == null) {
      var ids = PhotoTagLookup.ids(primitive.getKeys());
      if (!ids.isEmpty() && MainApplication.getMap() != null) {
        ensureViewer();
        viewer.taggedPhotos(primitive, ids);
      }
      return;
    }
    String osmId = primitive.getType().getAPIName().substring(0, 1) + primitive.getUniqueId();
    var layers = MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class);
    var local =
        layers.isEmpty()
            ? java.util.Map.<String, OsmPrimitive>of()
            : MappingEdits.mappedSuggestions(primitive.getDataSet());
    for (var layer : layers) {
      Place place = primitive.isNew() ? null : layer.forOsm(osmId);
      if (place == null)
        place =
            layer.places().stream()
                .filter(p -> local.get(p.fid()) == primitive)
                .findFirst()
                .orElse(null);
      if (place != null) {
        boolean wasTagged = viewer.cancelTaggedSelection();
        Place current = viewer.photoPositions().place();
        if (wasTagged || current == null || !current.fid().equals(place.fid())) layer.select(place);
        return;
      }
    }
    var ids = PhotoTagLookup.ids(primitive.getKeys());
    if (ids.isEmpty()) viewer.cancelTaggedSelection();
    else viewer.taggedPhotos(primitive, ids);
  }

  public FotoshiPlugin(PluginInformation info) {
    super(info);
    activate =
        new JosmAction(
            tr("Fotoshi | Place Photos"),
            "fotoshi",
            tr("Open place photos and review photographed places"),
            null,
            false) {
          private static final long serialVersionUID = 1L;

          @Override
          public void actionPerformed(ActionEvent event) {
            activateCoverage();
          }
        };
    menu = MainMenu.add(MainApplication.getMenu().imageryMenu, activate);
    SelectionEventManager.getInstance().addSelectionListenerForEdt(selection);
  }

  void activateCoverage() {
    if (MainApplication.getMap() == null) {
      new org.openstreetmap.josm.actions.NewAction().actionPerformed(null);
    }
    ensureViewer();
    if (MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class).isEmpty()) {
      CoverageLayer layer =
          new CoverageLayer(
              MainApplication.getMap().mapView,
              place -> viewer.place(place),
              message -> MainApplication.getMap().statusLine.setHelpText(message));
      layer.onPhotoSelected((place, photoId) -> viewer.photo(place, photoId));
      layer.updatePhotos(viewer.photoPositions());
      MainApplication.getLayerManager().addLayer(layer);
    }
    viewer.show();
    var data = MainApplication.getLayerManager().getEditDataSet();
    if (data != null && data.getSelected().size() == 1)
      selectObject(data.getSelected().iterator().next());
  }

  private void ensureViewer() {
    if (viewer == null) {
      viewer = new PhotoViewer();
      viewer.onPhotoPositions(
          update -> {
            for (CoverageLayer layer :
                MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class))
              layer.updatePhotos(update);
          });
    }
  }

  @Override
  public void mapFrameInitialized(MapFrame oldFrame, MapFrame newFrame) {
    if (newFrame == null && viewer != null) {
      viewer.destroy();
      viewer = null;
    }
  }

  @Override
  public void destroy() {
    SelectionEventManager.getInstance().removeSelectionListener(selection);
    MainApplication.getMenu().imageryMenu.remove(menu);
    activate.destroy();
    for (CoverageLayer layer :
        MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class))
      MainApplication.getLayerManager().removeLayer(layer);
    if (viewer != null) {
      viewer.destroy();
      viewer = null;
    }
  }
}
