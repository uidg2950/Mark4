/* Environment and Parameters*/
def clobber = params.CLOBBER
def repository = params.REPOSITORY
def cas_branch = params.CAS_BRANCH
def job_base_name = env.JOB_BASE_NAME
def verbose = env.VERBOSE
/* nodes */
def build_node_map =
[
    'mdm9615-le-5-5-1_amss_oem':          'mdm && build && dsu12',
]

def build_node = 'mdm && build && dsu14'
if(build_node_map.containsKey(repository))
{
    echo "INFO: overwriting default build node"
    build_node = build_node_map[repository]
}


/* Git */
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

/* Git CM */
def cm_branch = 'jenkins_working'
def cm_remote = 'buic-scm:p1/project/common/telematics-cm'
def remote = "buic-scm:p1/package/qualcomm/${repository}"


/* Execution calculated */
def build_tag = 'N/A'
def boot_buildid = 'N/A'

if (cas_branch != "master" && clobber != "true") {
    echo "WARNING: non-mainline branches require a cleanup!"
    // clobber="true"
}

/* Start execution */
node(build_node){
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    timestamps {
        stage('Bootstrap'){
            checkout([$class: 'GitSCM', branches: [[name: "${cas_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]]])
            checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}"]], userRemoteConfigs: [[url: "${cm_remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])
        } /* bootstrap */

        try {
            stage('Build'){
                sh "bash ${checkout_to}/linux/qualcomm/build_boot.sh ${clobber} ${repository} ${verbose}"
                build_tag = readFile('BUILD_DESCRIPTION.properties').trim().tokenize('=').getAt(1)
                boot_buildid = readFile('BOOT_BUILDID.properties').trim().tokenize('=').getAt(1)
                // Remove endline which causes joins to fail
        } /* build */

            /*
             *  Copies Qualcomm binaries plus the compiled artifacts
             */
            stage('Stage'){
                sh("echo FIXME")
                // deleteDir()
            } /* stage */
        } /* try */
        catch (err) {
            echo err.toString()
            currentBuild.result = 'FAILURE'
        } /* catch */
        finally {
            currentBuild.description = "${build_tag} - ${boot_buildid}"
        } /* finally */
    } /* timestamps */
}
/* End execution */