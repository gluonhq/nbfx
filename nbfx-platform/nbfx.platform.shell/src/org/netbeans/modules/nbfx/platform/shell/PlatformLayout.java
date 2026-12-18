/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.platform.shell;

import org.netbeans.api.nbfx.layout.LayoutRegistration;

/**
 * The neutral first-run layout: the navigator pane beside the editor pane. The area roles use the
 * names the platform's declared panes host, so the runtime matches them to the permanent panes.
 */
@LayoutRegistration(id = "default", xml = """
        <layout id="default" version="1">
          <areas>
            <area id="nbfx:explorer" kind="side" displayName="Navigator" location="start"
                  weight="0.3" presentation="tabbed"
                  capabilities="MINIMIZABLE MAXIMIZABLE DETACHABLE CLOSABLE MOVABLE REORDERABLE ACCEPTS_DROPS"
                  emptyPolicy="hide" order="0"/>
            <area id="nbfx:editor" kind="main" displayName="Editor" location="center"
                  weight="1.0" presentation="tabbed"
                  capabilities="MAXIMIZABLE SPLITTABLE DETACHABLE CLOSABLE MOVABLE REORDERABLE ACCEPTS_DROPS"
                  emptyPolicy="keep" order="1"/>
          </areas>
          <groups>
            <group id="nbfx:explorer.main" area="nbfx:explorer" kind="view"
                   capacity="many" lifetime="persistent"/>
            <group id="nbfx:editor.main" area="nbfx:editor" kind="editor"
                   capacity="many" lifetime="persistent"/>
          </groups>
          <tree>
            <split orientation="horizontal" dividers="0.3">
              <group ref="nbfx:explorer.main"/>
              <group ref="nbfx:editor.main"/>
            </split>
          </tree>
        </layout>
        """)
final class PlatformLayout {

    private PlatformLayout() {
    }
}
