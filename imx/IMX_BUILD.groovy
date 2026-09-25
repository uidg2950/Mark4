// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'
def verbose = env.VERBOSE == 'true'? "-x" : ""

// Declare variables at global level
def checkout_to
def workspace

/* Set environment for all nodes */
def env_list = [
    /* From build parameters */
    'PROJECT_IMAGE=' + params.PROJECT_IMAGE,
    'BRANCH=' + params.BRANCH,
    'MANIFEST=' + params.MANIFEST,
    'DISTRO=' + params.DISTRO,
    'MACHINE=' + params.MACHINE,
    'FETCH_ONLY=' + params.FETCH_ONLY,
    'CLOBBER=' + params.CLOBBER,
]

environment=[
    "http_proxy=http://cntlm:3128",
    "https_proxy=https://cntlm:3128",
]

node('nxp'){
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    try
    {
        timestamps
        {
            checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
            stage('Build'){
                withEnv(environment){
                    env_list.add("WORKSPACE=" + workspace)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/nxp/imx_build.sh ${env.WORKSPACE} ${env.PROJECT_IMAGE} ${env.BRANCH} ${env.MANIFEST} ${env.DISTRO} ${env.MACHINE} ${env.FETCH_ONLY} ${env.CLOBBER} ${VERBOSE}")
                    } /* withEnv */
                } /* withEnv */
            } /* stage */
            if (fileExists('build')){
                stage('Archive'){
                    archiveArtifacts artifacts: 'build/tmp/deploy/images/**', onlyIfSuccessful: true
                } /* stage */
            } /* fileExists */
            /*
             *  Pushes tags from the local build to buic-scm repository
             */
            stage('Publish')
            {
                withEnv(env_list)
                {
                    sh("bash ${verbose} ${checkout_to}/linux/nxp/sync_imx.sh ${env.MANIFEST}")
                }
            } /* publish */
        } /* timestamps */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        currentBuild.description = "${params.MANIFEST}"
    }
}
