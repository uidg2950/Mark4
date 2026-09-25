// The script triggers PayloadJob on every node.
// It uses Node and Label Parameter plugin to pass the job name to the payload job.
// The code will require approval of several Jenkins classes in the Script Security mode
def branches = [:]
def filter_by_label = 'dsu16'
def sandbox_dir="/u01/app/jenkins/workspace/Telematics/Z_Sandbox"
def names = nodeNames(filter_by_label)

for (int i=0; i<names.size(); ++i) {
  def nodeName = names[i];
  // Into each branch we put the pipeline code we want to execute
  branches["node_" + nodeName] = {
    node(nodeName) {
      echo "Triggering on " + nodeName
      sh("""[ -d "${sandbox_dir}" ] && rm -rfv "${sandbox_dir}" || echo "Directory ${sandbox_dir} does not exist" """)
    }
  }
}

// Now we trigger all branches
parallel branches

// This method collects a list of Node names from the current Jenkins instance
@NonCPS
def nodeNames(String label) {
    nodes = jenkins.model.Jenkins.instance.nodes.collect {
        node -> node.getLabelString().contains(label) ? node.name : null
    }
    // Filter all nulll elements
    nodes.removeAll(Collections.singleton(null))

    return nodes
}
