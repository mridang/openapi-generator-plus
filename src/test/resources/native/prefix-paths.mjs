// A normaliser script that touches what scripts use: the bound model classes, Java collections and the logger.
export function apply(openAPI, ruleConfig, logger) {
  const updated = new Paths();
  for (const entry of openAPI.getPaths().entrySet()) {
    updated.put('/scripted' + entry.getKey(), entry.getValue());
  }
  const names = new ArrayList();
  openAPI.getPaths().keySet().stream().filter((path) => path.startsWith('/')).forEach((path) => names.add(path));
  openAPI.setPaths(updated);
  logger.info('Prefixed {} paths of {}', names.size(), ruleConfig.get('value'));
}
