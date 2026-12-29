# Copyright 2026 agwlvssainokuni
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# 先に ./gradlew :backend:bootWar で WAR を作っておく。
FROM eclipse-temurin:25.0.5.1_2-jre-noble

RUN useradd --system --uid 10001 --home-dir /app mastersmith && mkdir -p /app /data && chown mastersmith /data
WORKDIR /app
COPY backend/build/libs/mastersmith-*.war app.war

USER mastersmith
ENV MS_DB_URL=jdbc:h2:file:/data/mastersmith
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.war"]
